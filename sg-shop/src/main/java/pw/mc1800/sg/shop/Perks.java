package pw.mc1800.sg.shop;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerExpChangeEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/** 消耗型花钱口：岛上飞行按分钟收费、限时急迫、经验加成。 */
final class Perks implements Listener {

    private static final NamespacedKey XP_UNTIL = new NamespacedKey("sgshop", "xp_until");
    private static final NamespacedKey FLY_UNTIL = new NamespacedKey("sgshop", "fly_until");

    private final ShopPlugin plugin;
    /** 正在飞的玩家 → 下次扣费时间。 */
    private final Map<UUID, Long> flying = new HashMap<>();

    Perks(ShopPlugin plugin) {
        this.plugin = plugin;
    }

    // ---------- 飞行 ----------

    boolean isFlying(Player p) {
        return flying.containsKey(p.getUniqueId());
    }

    void toggleFly(Player p) {
        Settings s = plugin.settings();
        if (!s.flyEnabled) {
            plugin.msg(p, "fly-disabled");
            return;
        }
        if (isFlying(p)) {
            stopFly(p, "fly-off");
            return;
        }
        String why = flyBlocked(p);
        if (why != null) {
            plugin.msg(p, why);
            return;
        }
        long pass = flyPassLeftMs(p);
        if (pass > 0) {
            flying.put(p.getUniqueId(), System.currentTimeMillis() + 60_000);
            p.setAllowFlight(true);
            plugin.send(p, Text.fill(plugin.getConfig().getString("messages.fly-on-pass",
                    "&a[飞行] 已开启（飞行卡还剩 {min} 分钟，期间不扣费），离开自己的岛自动关闭。再输一次 /feixing 关闭"),
                    "{min}", String.valueOf((pass + 59_999) / 60_000)));
            return;
        }
        if (!plugin.economy().withdraw(p, s.flyCostPerMinute)) {
            plugin.msg(p, "fly-no-money");
            return;
        }
        logFly(p);
        flying.put(p.getUniqueId(), System.currentTimeMillis() + 60_000);
        p.setAllowFlight(true);
        plugin.send(p, Text.fill(plugin.getConfig().getString("messages.fly-on",
                "&a[飞行] 已开启，每分钟 {cost} 金币，离开自己的岛自动关闭。再输一次 /feixing 关闭"),
                "{cost}", Catalog.fmt(s.flyCostPerMinute)));
    }

    /** null = 可以飞，否则返回消息键。 */
    private String flyBlocked(Player p) {
        if (p.getGameMode() != GameMode.SURVIVAL && p.getGameMode() != GameMode.ADVENTURE) {
            return "fly-gamemode";
        }
        Settings s = plugin.settings();
        if (!s.flyWorlds.isEmpty() && !s.flyWorlds.contains(p.getWorld().getName())) {
            return "fly-not-island";
        }
        if (!Bukkit.getPluginManager().isPluginEnabled("BentoBox")) {
            return "fly-no-bentobox";
        }
        return IslandHook.onOwnIsland(p) ? null : "fly-not-island";
    }

    /** 每秒调用一次。 */
    void tick() {
        long now = System.currentTimeMillis();
        double cost = plugin.settings().flyCostPerMinute;
        Iterator<Map.Entry<UUID, Long>> it = flying.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Long> e = it.next();
            Player p = Bukkit.getPlayer(e.getKey());
            if (p == null) {
                it.remove();
                continue;
            }
            String why = flyBlocked(p);
            if (why != null) {
                it.remove();
                disable(p);
                plugin.msg(p, why.equals("fly-gamemode") ? "fly-off" : "fly-left-island");
                continue;
            }
            // 换世界/重生/传送后服务器会把 allowFlight 重置为 false：还在扣费就必须能飞
            restoreAllowFlight(p);
            if (now >= e.getValue()) {
                if (flyPassLeftMs(p) > 0) {
                    e.setValue(now + 60_000);
                    continue;
                }
                Long until = p.getPersistentDataContainer().get(FLY_UNTIL, PersistentDataType.LONG);
                if (until != null) {
                    // 飞行卡刚用完：提示一次，之后按分钟扣费
                    p.getPersistentDataContainer().remove(FLY_UNTIL);
                    plugin.send(p, Text.fill(plugin.getConfig().getString("messages.fly-pass-ended",
                            "&e[飞行] 飞行卡已用完，继续飞每分钟 {cost} 金币（/feixing 关闭）"), "{cost}", Catalog.fmt(cost)));
                }
                if (!plugin.economy().withdraw(p, cost)) {
                    it.remove();
                    disable(p);
                    plugin.msg(p, "fly-no-money");
                    continue;
                }
                logFly(p);
                e.setValue(e.getValue() + 60_000);
            }
        }
    }

    private void logFly(Player p) {
        plugin.store().logSpend(p.getUniqueId(), p.getName(), "fly", "fly", 1, plugin.settings().flyCostPerMinute)
                .exceptionally(err -> null);
    }

    void stopFly(Player p, String msgKey) {
        if (flying.remove(p.getUniqueId()) != null) {
            disable(p);
        }
        if (msgKey != null) {
            plugin.msg(p, msgKey);
        }
    }

    private static void disable(Player p) {
        if (p.getGameMode() == GameMode.SURVIVAL || p.getGameMode() == GameMode.ADVENTURE) {
            boolean wasFlying = p.isFlying();
            p.setFlying(false);
            p.setAllowFlight(false);
            if (wasFlying) {
                p.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, 20 * 10, 0, true, false, true));
            }
        }
    }

    void stopAll() {
        for (UUID id : flying.keySet()) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) {
                disable(p);
            }
        }
        flying.clear();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        stopFly(e.getPlayer(), null);
    }

    private void restoreAllowFlight(Player p) {
        if (!p.getAllowFlight()) {
            p.setAllowFlight(true);
            plugin.send(p, plugin.getConfig().getString("messages.fly-restored",
                    "&a[飞行] 切换了维度，飞行模式仍在开启（仍按分钟扣费，/feixing 关闭）"));
        }
    }

    /** 换世界、传送、重生后下一 tick 重新判断：能飞就恢复飞行，不能飞就停止扣费并提示。 */
    private void recheckLater(Player p) {
        if (!isFlying(p)) {
            return;
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline() || !isFlying(p)) {
                return;
            }
            String why = flyBlocked(p);
            if (why != null) {
                stopFly(p, why.equals("fly-gamemode") ? "fly-off" : "fly-left-island");
            } else {
                restoreAllowFlight(p);
            }
        }, 2L);
    }

    @EventHandler
    public void onChangedWorld(PlayerChangedWorldEvent e) {
        recheckLater(e.getPlayer());
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent e) {
        recheckLater(e.getPlayer());
    }

    @EventHandler(ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        recheckLater(e.getPlayer());
    }

    // ---------- 限时增益 ----------

    private static int hasteMinutesLeft(Player p) {
        PotionEffect pe = p.getPotionEffect(PotionEffectType.HASTE);
        if (pe == null || pe.getAmplifier() != 1 || pe.isInfinite()) {
            return 0;
        }
        return pe.getDuration() / 20 / 60;
    }

    private static int xpMinutesLeft(Player p) {
        Long until = p.getPersistentDataContainer().get(XP_UNTIL, PersistentDataType.LONG);
        if (until == null) {
            return 0;
        }
        return (int) Math.max(0, (until - System.currentTimeMillis()) / 60_000);
    }

    /** 飞行卡剩余毫秒（现实时间，下线也计时）。 */
    private static long flyPassLeftMs(Player p) {
        Long until = p.getPersistentDataContainer().get(FLY_UNTIL, PersistentDataType.LONG);
        return until == null ? 0 : Math.max(0, until - System.currentTimeMillis());
    }

    boolean canAdd(Player p, ShopMenu.Offer o) {
        int left = switch (o.kind()) {
            case HASTE -> hasteMinutesLeft(p);
            case FLY -> (int) (flyPassLeftMs(p) / 60_000);
            default -> xpMinutesLeft(p);
        };
        return left + o.minutes() <= o.maxMinutes();
    }

    void add(Player p, ShopMenu.Offer o) {
        if (o.kind() == ShopMenu.Kind.HASTE) {
            PotionEffect pe = p.getPotionEffect(PotionEffectType.HASTE);
            int ticks = o.minutes() * 60 * 20;
            if (pe != null && pe.getAmplifier() == 1 && !pe.isInfinite()) {
                ticks += pe.getDuration();
            }
            p.removePotionEffect(PotionEffectType.HASTE);
            p.addPotionEffect(new PotionEffect(PotionEffectType.HASTE, ticks, 1, true, false, true));
        } else {
            NamespacedKey key = o.kind() == ShopMenu.Kind.FLY ? FLY_UNTIL : XP_UNTIL;
            long now = System.currentTimeMillis();
            Long until = p.getPersistentDataContainer().get(key, PersistentDataType.LONG);
            long base = until == null || until < now ? now : until;
            p.getPersistentDataContainer().set(key, PersistentDataType.LONG, base + o.minutes() * 60_000L);
            if (o.kind() == ShopMenu.Kind.FLY) {
                plugin.send(p, plugin.getConfig().getString("messages.fly-pass-bought",
                        "&a[飞行] 飞行卡已生效，在自己的岛上输入 /feixing 开启飞行，期间不扣费（现实时间计时，下线也计时）"));
            }
        }
    }

    @EventHandler
    public void onExp(PlayerExpChangeEvent e) {
        if (e.getAmount() <= 0 || xpMinutesLeft(e.getPlayer()) <= 0
                && !hasXpBoost(e.getPlayer())) {
            return;
        }
        double v = e.getAmount() * plugin.getConfig().getDouble("perks.xp-multiplier", 1.5);
        int whole = (int) Math.floor(v);
        if (ThreadLocalRandom.current().nextDouble() < v - whole) {
            whole++;
        }
        e.setAmount(whole);
    }

    private static boolean hasXpBoost(Player p) {
        Long until = p.getPersistentDataContainer().get(XP_UNTIL, PersistentDataType.LONG);
        return until != null && until > System.currentTimeMillis();
    }
}
