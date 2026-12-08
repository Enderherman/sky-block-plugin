package pw.mc1800.sg.mini;

import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.meta.FireworkMeta;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 跑酷进度：计时、到关判定、通关、复活点、保存 */
public final class ParkourService implements Listener {

    private final MiniPlugin plugin;
    private final Map<UUID, Map<String, Progress>> data = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastTick = new HashMap<>();
    private final Map<UUID, Integer> poolWins = new ConcurrentHashMap<>();

    public ParkourService(MiniPlugin plugin) {
        this.plugin = plugin;
    }

    // ------------------------------------------------------------ 数据

    public Progress progress(Player p, Course c) {
        Map<String, Progress> m = data.get(p.getUniqueId());
        if (m == null) return null;
        return m.computeIfAbsent(c.id, Progress::new);
    }

    public int poolWins(Player p) {
        return poolWins.getOrDefault(p.getUniqueId(), 0);
    }

    public void load(Player p) {
        UUID id = p.getUniqueId();
        plugin.store().load(id).whenComplete((map, err) -> {
            if (err != null) {
                plugin.database().logError("读取跑酷进度 " + p.getName(), err);
                return;
            }
            data.put(id, new ConcurrentHashMap<>(map));
            // 以前通关过的补发称号
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!p.isOnline()) return;
                for (Course c : plugin.courses().values()) {
                    Progress pr = map.get(c.id);
                    if (!c.titleId.isEmpty() && pr != null && pr.bestMs > 0 && pr.finishes > 0) giveTitle(p.getName(), c);
                }
            });
        });
        plugin.store().poolOf(id).thenAccept(a -> poolWins.put(id, a[0]));
    }

    public void save(Player p) {
        Map<String, Progress> m = data.get(p.getUniqueId());
        if (m == null) return;
        List<Progress> copy = new ArrayList<>();
        for (Progress pr : m.values()) {
            Progress c = new Progress(pr.course);
            c.active = pr.active; c.level = pr.level; c.maxLevel = pr.maxLevel; c.runMs = pr.runMs;
            c.levelStartMs = pr.levelStartMs; c.bestLevel = pr.bestLevel; c.bestLevelAt = pr.bestLevelAt;
            c.bestMs = pr.bestMs; c.finishes = pr.finishes;
            copy.add(c);
            pr.dirty = false;
        }
        if (copy.isEmpty()) return;
        plugin.store().save(p.getUniqueId(), p.getName(), copy)
                .exceptionally(t -> { plugin.database().logError("保存跑酷进度 " + p.getName(), t); return null; });
    }

    public void saveAll() {
        for (Player p : Bukkit.getOnlinePlayers()) save(p);
    }

    public void saveDirty() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            Map<String, Progress> m = data.get(p.getUniqueId());
            if (m != null && m.values().stream().anyMatch(x -> x.dirty)) save(p);
        }
    }

    /** 管理员改最快通关时间（在线改缓存再存；离线直接改库） */
    public void setBestTime(String name, Course c, long ms, org.bukkit.command.CommandSender report) {
        Player t = Bukkit.getPlayerExact(name);
        if (t != null) {
            Progress pr = progress(t, c);
            if (pr == null) { report.sendMessage("该玩家数据还没读完，稍后再试"); return; }
            pr.bestMs = ms;
            if (pr.finishes < 1) pr.finishes = 1;
            bestLevel(pr, c.levels() + 1);
            pr.dirty = true;
            save(t);
            report.sendMessage("已改 " + name + " 的 " + c.name + " 最快通关为 " + Text.time(ms));
            plugin.refreshTops();
            return;
        }
        plugin.store().setBest(name, c.id, ms, c.levels() + 1).whenComplete((n, err) -> Bukkit.getScheduler().runTask(plugin, () -> {
            if (err != null) { report.sendMessage("失败：" + err.getMessage()); return; }
            report.sendMessage(n > 0 ? "已改 " + name + " 的 " + c.name + " 最快通关为 " + Text.time(ms) + "（离线，改了 " + n + " 行）"
                    : "库里没有 " + name + " 在 " + c.name + " 的记录，没改");
            plugin.refreshTops();
        }));
    }

    public void bumpPoolWins(UUID id) {
        poolWins.merge(id, 1, Integer::sum);
    }

    // ------------------------------------------------------------ 每 2 tick

    public void tick() {
        long now = System.currentTimeMillis();
        for (Player p : Bukkit.getOnlinePlayers()) {
            Course c = plugin.courseIn(p.getWorld());
            UUID id = p.getUniqueId();
            if (c == null) {
                lastTick.remove(id);
                continue;
            }
            Progress pr = progress(p, c);
            if (pr == null) continue;
            Long last = lastTick.put(id, now);
            if (pr.active && last != null) {
                long dt = Math.min(now - last, 1000);
                pr.runMs += dt;
            }
            Location loc = p.getLocation();
            if (loc.getY() < c.voidY) {
                p.teleport(pr.active ? c.spot(Math.max(1, pr.level)) : pr.practiceLevel > 0 ? c.spot(pr.practiceLevel) : c.entryLocation());
                p.setFallDistance(0);
                continue;
            }
            int pt = c.pointAt(loc);
            if (pt == 1 && c.clearInventory) clearKeepMenu(p);
            if (pt > 0) reach(p, c, pr, pt);
            if (pr.active && c.atFinish(loc)) finish(p, c, pr);
        }
    }

    private void reach(Player p, Course c, Progress pr, int level) {
        if (!pr.active) {
            if (level != 1) {
                if (pr.practiceLevel > 0 && level > pr.practiceLevel) pr.practiceLevel = level;
                return;
            }
            pr.practiceLevel = 0;
            pr.startRun();
            p.showTitle(Title.title(Text.c("&a&l计时开始！"), Text.c("&e" + c.name + " &f· 第 1/" + c.levels() + " 关"),
                    Title.Times.times(Duration.ofMillis(200), Duration.ofMillis(1500), Duration.ofMillis(400))));
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1f, 1.6f);
            bestLevel(pr, 1);
            return;
        }
        if (level <= pr.level) return;
        pr.level = level;
        pr.levelStartMs = pr.runMs;
        if (level > pr.maxLevel) pr.maxLevel = level;
        bestLevel(pr, level);
        pr.dirty = true;
        p.showTitle(Title.title(Text.c("&b第 &e" + level + " &b关"), Text.c("&f累计 &a" + Text.time(pr.runMs)),
                Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(1200), Duration.ofMillis(300))));
        p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1.2f);
        save(p);
    }

    private void bestLevel(Progress pr, int level) {
        if (level > pr.bestLevel) {
            pr.bestLevel = level;
            pr.bestLevelAt = System.currentTimeMillis();
            pr.dirty = true;
        }
    }

    public void finish(Player p, Course c, Progress pr) {
        if (!pr.active) return;
        pr.active = false;
        pr.finishes++;
        boolean record = pr.bestMs == 0 || pr.runMs < pr.bestMs;
        if (record) pr.bestMs = pr.runMs;
        bestLevel(pr, c.levels() + 1);
        pr.dirty = true;
        save(p);
        String t = Text.time(pr.runMs);
        p.showTitle(Title.title(Text.c("&6&l恭喜通关！"), Text.c("&e" + c.name + " &f用时 &a" + t + (record ? " &d(新纪录)" : "")),
                Title.Times.times(Duration.ofMillis(200), Duration.ofSeconds(4), Duration.ofMillis(800))));
        p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
        Bukkit.broadcast(Text.c(plugin.prefix() + "&e" + p.getName() + " &f通关了 &b" + c.name + "&f，用时 &a" + t
                + (record ? " &d(个人新纪录)" : "") + "&f！"));
        firework(p.getLocation());
        giveTitle(p.getName(), c);
        plugin.refreshTops();
    }

    /** 通关称号交给 SG-Title（全服通用）；已有就不重复发 */
    public void giveTitle(String name, Course c) {
        if (c.titleId.isEmpty() || !Bukkit.getPluginManager().isPluginEnabled("SG-Title")) return;
        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "sgtitle give " + name + " " + c.titleId);
    }

    private void firework(Location l) {
        World w = l.getWorld();
        if (w == null) return;
        for (int i = 0; i < 3; i++) {
            Firework fw = w.spawn(l.clone().add(i - 1, 1, 0), Firework.class);
            FireworkMeta m = fw.getFireworkMeta();
            m.addEffect(FireworkEffect.builder().with(FireworkEffect.Type.STAR)
                    .withColor(Color.RED, Color.LIME, Color.WHITE).withFade(Color.YELLOW).trail(true).build());
            m.setPower(1);
            fw.setFireworkMeta(m);
        }
    }

    // ------------------------------------------------------------ 操作

    /** 进入图：有进行中的一轮就回到当前关，否则去入口 */
    public void join(Player p, Course c) {
        if (c.world() == null) {
            p.sendMessage(Text.c(plugin.prefix() + "&c这张图还没加载，请联系管理员。"));
            return;
        }
        Progress pr = progress(p, c);
        if (pr != null && pr.active && pr.level >= 1) {
            p.teleport(c.spot(pr.level));
            p.sendMessage(Text.c(plugin.prefix() + "&f回到 &b" + c.name + " &f第 &e" + pr.level + " &f关，计时继续。输入 &e/pk &f选关或重来。"));
        } else {
            p.teleport(c.entryLocation());
            p.sendMessage(Text.c(plugin.prefix() + "&f欢迎来到 &b" + c.name + (c.author.isEmpty() ? "" : " &f(作者 &e" + c.author + "&f)")
                    + "&f，到达第 1 关开始计时。"));
        }
        if (!c.warning.isEmpty()) {
            p.showTitle(Title.title(Text.c(c.warning.get(0)), Text.c(c.warning.size() > 1 ? c.warning.get(1) : ""),
                    Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(4), Duration.ofMillis(800))));
            for (String line : c.warning) p.sendMessage(Text.c(plugin.prefix() + line));
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 1f, 0.6f);
        }
    }

    public boolean teleportLevel(Player p, Course c, int level) {
        Progress pr = progress(p, c);
        if (pr == null || level < 1) return false;
        if (!pr.active) {
            // 练习：去到过的最高关以内，不改本轮进度
            if (level > Math.min(pr.bestLevel, c.levels())) return false;
            pr.practiceLevel = level;
            p.teleport(c.spot(level));
            p.setFallDistance(0);
            return true;
        }
        if (level > pr.maxLevel) return false;
        pr.level = level;
        pr.levelStartMs = pr.runMs;
        pr.dirty = true;
        p.teleport(c.spot(level));
        p.setFallDistance(0);
        p.playSound(p.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.6f, 1.4f);
        return true;
    }

    public void restart(Player p, Course c) {
        Progress pr = progress(p, c);
        if (pr == null) return;
        pr.active = false;
        pr.practiceLevel = 0;
        pr.level = 0;
        pr.maxLevel = 0;
        pr.runMs = 0;
        pr.levelStartMs = 0;
        pr.dirty = true;
        save(p);
        p.teleport(c.entryLocation());
        p.sendMessage(Text.c(plugin.prefix() + "&f已重置本轮进度，到达第 1 关重新计时。历史记录保留。"));
    }

    // ------------------------------------------------------------ 事件

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        load(e.getPlayer());
        // 进服一律到主城（不在跑酷图里断线重连也是；回图用 /pk）
        if (plugin.getConfig().getBoolean("hub.spawn-on-join", true)) {
            e.getPlayer().teleport(plugin.hub().spawn());
            // 主城不该有跑酷图里的东西（旧版本带出来的鞘翅等）
            clearKeepMenu(e.getPlayer());
        }
        syncTags(e.getPlayer());
    }

    private static final org.bukkit.NamespacedKey MENU_KEY = new org.bukkit.NamespacedKey("sg-hub", "menu_item");
    private static final org.bukkit.NamespacedKey SNOW_KEY = new org.bukkit.NamespacedKey("sg-mini", "snowball");

    /** 清空背包、盔甲、副手，只保留 SG-Hub 菜单物品；有东西被清才提示 */
    public void clearKeepMenu(Player p) {
        org.bukkit.inventory.PlayerInventory inv = p.getInventory();
        boolean any = false;
        for (int i = 0; i < inv.getSize(); i++) {
            org.bukkit.inventory.ItemStack it = inv.getItem(i);
            if (it == null || it.getType().isAir()) continue;
            if (it.hasItemMeta() && it.getItemMeta().getPersistentDataContainer().has(MENU_KEY)) continue;
            boolean snow = it.hasItemMeta() && it.getItemMeta().getPersistentDataContainer().has(SNOW_KEY);
            inv.setItem(i, null);
            if (!snow) any = true; // 主城雪球会自动补，不算
        }
        if (any) {
            p.setItemOnCursor(null);
            p.sendActionBar(Text.c("&e背包里跑酷地图的物品已清空"));
        }
    }

    /** 给地图自带数据包用的标签 sg_<图>：只有在这张图里的玩家才有 */
    public void syncTags(Player p) {
        Course now = plugin.courseIn(p.getWorld());
        for (Course c : plugin.courses().values()) {
            if (c != now) p.removeScoreboardTag("sg_" + c.id);
        }
        if (now != null) p.addScoreboardTag("sg_" + now.id);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        save(e.getPlayer());
        plugin.hub().takeCue(e.getPlayer());
        plugin.hub().leavePool(e.getPlayer(), " 下线了，本局结束");
        plugin.hub().forget(e.getPlayer());
        UUID id = e.getPlayer().getUniqueId();
        lastTick.remove(id);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (Bukkit.getPlayer(id) == null) {
                data.remove(id);
                poolWins.remove(id);
            }
        }, 40L);
    }

    @EventHandler
    public void onWorld(PlayerChangedWorldEvent e) {
        lastTick.remove(e.getPlayer().getUniqueId());
        for (Course c : plugin.courses().values()) {
            if (c.clearInventory && c.isFamily(e.getFrom()) && !c.isFamily(e.getPlayer().getWorld())) clearKeepMenu(e.getPlayer());
        }
        syncTags(e.getPlayer());
        if (plugin.courseIn(e.getFrom()) != null) save(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onRespawn(PlayerRespawnEvent e) {
        Player p = e.getPlayer();
        Course c = plugin.courseIn(p.getWorld());
        if (c == null || c.world() == null) {
            if (!e.isBedSpawn() && !e.isAnchorSpawn()) e.setRespawnLocation(plugin.hub().spawn());
            return;
        }
        Progress pr = progress(p, c);
        e.setRespawnLocation(pr != null && pr.active ? c.spot(Math.max(1, pr.level)) : c.entryLocation());
    }

    @EventHandler(ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        World w = p.getWorld();
        if (plugin.isSafeWorld(w)) {
            e.setCancelled(true);
            return;
        }
        Course c = plugin.courseIn(w);
        if (c != null && c.noFallDamage && e.getCause() == EntityDamageEvent.DamageCause.FALL) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onFood(FoodLevelChangeEvent e) {
        if (plugin.noHunger() && e.getFoodLevel() < e.getEntity().getFoodLevel()) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPortal(PlayerPortalEvent e) {
        Course c = plugin.courseIn(e.getFrom().getWorld());
        if (c == null) {
            // 主城的传送门只是装饰，由 SG-Mini 区域触发
            if (plugin.isSafeWorld(e.getFrom().getWorld())) e.setCancelled(true);
            return;
        }
        e.setCancelled(true);
        if (c.portalTo != null) {
            Player p = e.getPlayer();
            Progress pr = progress(p, c);
            if (pr != null && pr.active && pr.maxLevel >= c.levels()) finish(p, c, pr);
            Location to = c.portalTo.clone();
            to.setWorld(c.world());
            Bukkit.getScheduler().runTask(plugin, () -> { p.teleport(to); p.setFallDistance(0); });
            return;
        }
        if ("portal".equals(c.finishType)) {
            Progress pr = progress(e.getPlayer(), c);
            if (pr != null && pr.active && pr.maxLevel >= c.levels()) finish(e.getPlayer(), c, pr);
            else if (pr != null && pr.active) e.getPlayer().sendMessage(Text.c(plugin.prefix() + "&c还有关卡没走完哦！"));
        }
    }
}
