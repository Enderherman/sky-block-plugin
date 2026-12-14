package pw.mc1800.sg.board;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.scheduler.BukkitTask;
import pw.mc1800.sg.board.land.LandHook;

/** 读秒传送、冷却、被打后不能传（B5）。 */
final class Teleports implements Listener {

    private record Pending(int slot, Location from, BukkitTask task) {}

    private final BoardPlugin plugin;
    private final Map<UUID, Pending> pending = new HashMap<>();
    private final Map<UUID, Long> cooldown = new HashMap<>();
    private final Map<UUID, Long> combat = new HashMap<>();

    Teleports(BoardPlugin plugin) {
        this.plugin = plugin;
    }

    /** 能不能从这里发起传送：只有主城（menu-teleport-worlds）里能传。返回 null 表示可以。 */
    String whereDenied(Player p) {
        Settings s = plugin.settings();
        String world = p.getWorld().getName();
        if (s.denyWorlds().contains(world)) {
            return "这里不能用公告栏传送";
        }
        if (!s.menuTeleportWorlds().isEmpty() && !s.menuTeleportWorlds().contains(world)
                && !p.hasPermission("sg.board.bypass.world")) {
            return "在主城里才能传送，先回主城";
        }
        if (plugin.inArena(p.getLocation())) {
            return "演武场里不能用公告栏传送";
        }
        return null;
    }

    /** 发起去第 no 块的店。 */
    void start(Player p, int no) {
        Slot s = plugin.slot(no);
        if (s == null || s.isEmpty()) {
            plugin.msg(p, "<yellow>这块还空着");
            return;
        }
        if (s.isGrace()) {
            plugin.msg(p, "<yellow>这家店的告示牌到期了，暂时不能传送");
            return;
        }
        boolean own = p.getUniqueId().equals(s.owner);
        if (s.closed && !own) {
            plugin.msg(p, "<yellow>这家店打烊了");
            return;
        }
        String where = whereDenied(p);
        if (where != null) {
            plugin.msg(p, "<red>" + where);
            return;
        }
        if (p.isInsideVehicle()) {
            plugin.msg(p, "<red>先下坐骑再传送");
            return;
        }
        boolean bypass = p.hasPermission("sg.board.bypass.cooldown");
        long now = System.currentTimeMillis();
        Long tag = combat.get(p.getUniqueId());
        if (!bypass && tag != null && tag > now) {
            plugin.msg(p, "<red>刚被人打过，" + ((tag - now) / 1000 + 1) + " 秒后才能传送");
            return;
        }
        Long cd = cooldown.get(p.getUniqueId());
        if (!bypass && cd != null && cd > now) {
            plugin.msg(p, "<red>传送冷却中，" + ((cd - now) / 1000 + 1) + " 秒后再试");
            return;
        }
        Pending old = pending.remove(p.getUniqueId());
        if (old != null) {
            old.task.cancel();
            if (old.slot == no) {
                plugin.msg(p, "<gray>传送取消了");
                return;
            }
        }
        // 先查一遍，失效的不用读秒
        LandHook.TpCheck check = plugin.validate(s, p);
        if (check.result() != LandHook.TpCheck.Result.OK) {
            plugin.msg(p, check.result() == LandHook.TpCheck.Result.UNWELCOME
                    ? "<red>店主不欢迎你" : "<red>这家店的传送点暂时失效了");
            return;
        }
        int secs = bypass ? 0 : plugin.settings().warmup();
        if (secs <= 0) {
            finish(p, no);
            return;
        }
        Location from = p.getLocation();
        int[] left = {secs};
        BukkitTask task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!p.isOnline()) {
                cancel(p, null);
                return;
            }
            if (left[0] <= 0) {
                Pending pd = pending.remove(p.getUniqueId());
                if (pd != null) {
                    pd.task.cancel();
                }
                finish(p, no);
                return;
            }
            // 倒计时发聊天框（动作栏被 AuraSkills 血量/魔法常驻占着，用户 12-14 要求）
            if (left[0] == secs) {
                plugin.msg(p, "<gold>原地别动，" + secs + " 秒后传送到 " + BoardPlugin.two(no) + " 号的店…");
            } else {
                plugin.msg(p, "<gold>" + left[0] + "…");
            }
            left[0]--;
        }, 0L, 20L);
        pending.put(p.getUniqueId(), new Pending(no, from, task));
    }

    private void finish(Player p, int no) {
        Slot s = plugin.slot(no);
        if (s == null || !s.isActive()) {
            plugin.msg(p, "<yellow>这家店的告示牌已经不在了");
            return;
        }
        LandHook.TpCheck check = plugin.validate(s, p);
        if (check.result() != LandHook.TpCheck.Result.OK) {
            plugin.msg(p, check.result() == LandHook.TpCheck.Result.UNWELCOME
                    ? "<red>店主不欢迎你" : "<red>这家店的传送点暂时失效了");
            return;
        }
        Location target = check.target();
        cooldown.put(p.getUniqueId(), System.currentTimeMillis() + plugin.settings().tpCooldown() * 1000L);
        recordBack(p);
        boolean own = p.getUniqueId().equals(s.owner);
        String shop = s.hasText() ? s.line(0) : s.ownerName + " 的店";
        String owner = s.ownerName;
        long rentId = s.rentId;
        p.teleportAsync(target, PlayerTeleportEvent.TeleportCause.PLUGIN).thenAccept(ok -> {
            if (!ok) {
                plugin.msg(p, "<red>传送失败了（可能被别的插件拦下）");
                return;
            }
            p.showTitle(Title.title(Component.text(shop, NamedTextColor.GOLD),
                    Component.text("欢迎光临 · 店主 " + owner, NamedTextColor.YELLOW)));
            if (!own) {
                UUID v = p.getUniqueId();
                plugin.database().query(c -> Repo.visit(c, rentId, v)).thenAccept(first -> {
                    if (first) {
                        Bukkit.getScheduler().runTask(plugin, () -> {
                            Slot now = plugin.slot(no);
                            if (now != null && now.rentId == rentId) {
                                now.visits++;
                                plugin.signs().render(no);
                            }
                        });
                    }
                });
            }
        });
    }

    /** 有 EssentialsX 时把现在的位置记成 /back 的位置。 */
    private void recordBack(Player p) {
        try {
            var ess = Bukkit.getPluginManager().getPlugin("Essentials");
            if (ess == null || !ess.isEnabled()) {
                return;
            }
            Method getUser = ess.getClass().getMethod("getUser", Player.class);
            Object user = getUser.invoke(ess, p);
            if (user != null) {
                user.getClass().getMethod("setLastLocation").invoke(user);
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // 版本不对就不记 /back
        }
    }

    void cancel(Player p, String why) {
        Pending pd = pending.remove(p.getUniqueId());
        if (pd != null) {
            pd.task.cancel();
            if (why != null && p.isOnline()) {
                plugin.msg(p, "<red>传送取消了：" + why);
            }
        }
    }

    void cancelAll() {
        for (Pending pd : pending.values()) {
            pd.task.cancel();
        }
        pending.clear();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        if (!plugin.settings().cancelOnMove()) {
            return;
        }
        Pending pd = pending.get(e.getPlayer().getUniqueId());
        if (pd == null) {
            return;
        }
        Location to = e.getTo();
        if (to.getBlockX() != pd.from.getBlockX() || to.getBlockY() != pd.from.getBlockY()
                || to.getBlockZ() != pd.from.getBlockZ() || to.getWorld() != pd.from.getWorld()) {
            cancel(e.getPlayer(), "你动了");
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p)) {
            return;
        }
        if (plugin.settings().cancelOnDamage()) {
            cancel(p, "你受伤了");
        }
        if (e instanceof EntityDamageByEntityEvent be) {
            boolean byPlayer = be.getDamager() instanceof Player
                    || (be.getDamager() instanceof Projectile pr && pr.getShooter() instanceof Player);
            if (byPlayer) {
                combat.put(p.getUniqueId(), System.currentTimeMillis() + plugin.settings().combatTag() * 1000L);
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        cancel(e.getPlayer(), null);
    }
}
