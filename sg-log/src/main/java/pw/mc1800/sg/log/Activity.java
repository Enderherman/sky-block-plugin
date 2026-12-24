package pw.mc1800.sg.log;

import java.io.File;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.plugin.Plugin;

/** 原来日志里没有、或者看不清的玩家行为：死亡地点、换世界、金币变动。 */
final class Activity implements Listener {

    private static final String BALANCE_EVENT = "dev.alexisbinh.openeco.event.BalanceChangedEvent";

    private static final class Money {
        BigDecimal from;
        BigDecimal to;
        int count;
        long first;
        long last;
    }

    private final LogPlugin plugin;
    private final Map<UUID, Money> money = new HashMap<>();
    private boolean death;
    private boolean worldChange;
    private boolean moneyOn;
    private long mergeMs;
    private long mergeMaxMs;

    Activity(LogPlugin plugin) {
        this.plugin = plugin;
    }

    void start() {
        reload();
        Bukkit.getPluginManager().registerEvents(this, plugin);
        // 等经济插件都加载完再接
        Bukkit.getScheduler().runTask(plugin, this::hookMoney);
        Bukkit.getScheduler().runTaskTimer(plugin, () -> flush(false), 40, 40);
    }

    void reload() {
        YamlConfiguration y = YamlConfiguration.loadConfiguration(new File(plugin.getDataFolder(), "config.yml"));
        death = y.getBoolean("events.death", true);
        worldChange = y.getBoolean("events.world-change", true);
        moneyOn = y.getBoolean("events.money", true);
        mergeMs = y.getLong("money-merge-seconds", 15) * 1000;
        mergeMaxMs = y.getLong("money-merge-max-seconds", 60) * 1000;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent e) {
        if (!death) {
            return;
        }
        Player p = e.getEntity();
        Component msg = e.deathMessage();
        if (msg != null) {
            plugin.ownDeath(PlainTextComponentSerializer.plainText().serialize(msg));
        }
        Location l = p.getLocation();
        plugin.getLogger().info("[死亡] " + p.getName() + " " + cause(e) + "，在 "
                + plugin.rules().world(l.getWorld().getName()) + " "
                + l.getBlockX() + "," + l.getBlockY() + "," + l.getBlockZ());
    }

    private static String cause(PlayerDeathEvent e) {
        Entity killer = e.getDamageSource().getCausingEntity();
        EntityDamageEvent last = e.getEntity().getLastDamageCause();
        String how = last == null ? "死亡" : switch (last.getCause()) {
            case FALL -> "摔死";
            case LAVA -> "掉进岩浆";
            case FIRE, FIRE_TICK, CAMPFIRE, HOT_FLOOR -> "烧死";
            case DROWNING -> "淹死";
            case VOID -> "掉进虚空";
            case WITHER -> "凋零而死";
            case POISON, MAGIC -> "被魔法或药水毒死";
            case STARVATION -> "饿死";
            case SUFFOCATION, CRAMMING -> "闷死";
            case BLOCK_EXPLOSION, ENTITY_EXPLOSION -> "被炸死";
            case PROJECTILE -> "被射死";
            case FLY_INTO_WALL -> "飞行撞墙";
            case FREEZE -> "冻死";
            case LIGHTNING -> "被雷劈死";
            case CONTACT, THORNS -> "被扎死";
            case FALLING_BLOCK -> "被砸死";
            case SONIC_BOOM -> "被音波震死";
            case KILL, SUICIDE -> "被指令杀死";
            default -> "死亡";
        };
        if (killer == null || killer.equals(e.getEntity())) {
            return how;
        }
        String name = PlainTextComponentSerializer.plainText().serialize(
                killer instanceof Player k ? Component.text("玩家 " + k.getName())
                        : killer.customName() != null ? killer.customName() : killer.name());
        return "被 " + name + " 杀死" + (how.equals("死亡") ? "" : "（" + how + "）");
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorld(PlayerChangedWorldEvent e) {
        if (worldChange) {
            plugin.getLogger().info("[换世界] " + e.getPlayer().getName() + " 从 "
                    + plugin.rules().world(e.getFrom().getName()) + " 到 "
                    + plugin.rules().world(e.getPlayer().getWorld().getName()));
        }
    }

    /** 不编译依赖 OpenEco：没装或接口变了就只是不记金币。 */
    private void hookMoney() {
        Plugin eco = Bukkit.getPluginManager().getPlugin("openeco");
        if (eco == null) {
            return;
        }
        try {
            Class<? extends Event> c = Class.forName(BALANCE_EVENT, false, eco.getClass().getClassLoader())
                    .asSubclass(Event.class);
            Method id = c.getMethod("getPlayerId");
            Method before = c.getMethod("getOldBalance");
            Method after = c.getMethod("getNewBalance");
            Bukkit.getPluginManager().registerEvent(c, this, EventPriority.MONITOR, (l, ev) -> {
                if (!moneyOn || !c.isInstance(ev)) {
                    return;
                }
                try {
                    changed((UUID) id.invoke(ev), (BigDecimal) before.invoke(ev), (BigDecimal) after.invoke(ev));
                } catch (ReflectiveOperationException ex) {
                    moneyOn = false;
                    plugin.getLogger().warning("读不到金币变动，已停止记录金币：" + ex);
                }
            }, plugin, true);
        } catch (ReflectiveOperationException | ClassCastException ex) {
            plugin.getLogger().warning("接不上 OpenEco 的金币变动，控制台不会显示金币：" + ex);
        }
    }

    private void changed(UUID id, BigDecimal before, BigDecimal after) {
        long now = System.currentTimeMillis();
        synchronized (money) {
            Money m = money.get(id);
            if (m == null) {
                m = new Money();
                m.from = before;
                m.first = now;
                money.put(id, m);
            }
            m.to = after;
            m.last = now;
            m.count++;
        }
    }

    void flushAll() {
        flush(true);
    }

    private void flush(boolean all) {
        long now = System.currentTimeMillis();
        Map<UUID, Money> ready = new HashMap<>();
        synchronized (money) {
            money.entrySet().removeIf(en -> {
                Money m = en.getValue();
                if (!all && now - m.last < mergeMs && now - m.first < mergeMaxMs) {
                    return false;
                }
                ready.put(en.getKey(), m);
                return true;
            });
        }
        List<String> lines = new ArrayList<>();
        ready.forEach((id, m) -> {
            BigDecimal d = m.to.subtract(m.from);
            if (d.signum() == 0) {
                return;
            }
            Player online = Bukkit.getPlayer(id);
            String name = online != null ? online.getName() : Bukkit.getOfflinePlayer(id).getName();
            if (name == null) {
                return; // 公会资金之类的非玩家账户
            }
            lines.add("[金币] " + name + " " + (d.signum() > 0 ? "+" : "") + fmt(d) + "，余额 " + fmt(m.to)
                    + (m.count > 1 ? "（" + m.count + " 笔）" : ""));
        });
        lines.forEach(plugin.getLogger()::info);
    }

    private static String fmt(BigDecimal v) {
        BigDecimal r = v.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros();
        return (r.scale() < 0 ? r.setScale(0) : r).toPlainString();
    }
}
