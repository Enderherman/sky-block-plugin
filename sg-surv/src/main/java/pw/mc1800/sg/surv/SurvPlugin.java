package pw.mc1800.sg.surv;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PotionSplashEvent;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.projectiles.ProjectileSource;
import pw.mc1800.sg.yaml.SafeYaml;

import java.io.File;
import java.io.IOException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 生存一区专用：
 * 1. 演武场以外不能 PVP；演武场里打起来后一小段时间不能传送走；
 * 2. 资源世界死亡：资源世界有床/锚回床，否则回主城；其它世界死亡：床在建筑/公会世界回床，否则回主城；
 * 3. /rtp 随机传送到资源世界（环形范围、冷却）；
 * 4. /jianzhu /yanwu 传送点；
 * 5. 资源世界每两周定时重置（MV regen），提前几天公告、进服也提醒；重置后还在资源世界里下线的玩家上线时送回主城。
 * 6. 拍卖行上架数量超过手上那一叠时从背包凑（{@link AuctionBulk}）。
 */
public final class SurvPlugin extends JavaPlugin implements Listener {

    private final Map<UUID, Long> rtpCooldown = new HashMap<>();
    private final Set<UUID> rtpBusy = new HashSet<>();
    /** 演武场里最后一次打人或被打的时间 */
    private final Map<UUID, Long> fighting = new HashMap<>();
    private NamespacedKey seenResetKey;
    private File dataFile;
    private long lastReset;
    private long lastWarnFor = -1;
    private int lastWarnMinute = -1;
    /** 发过的提前几天公告：「重置时间:天数」 */
    private String lastNotice;
    private long lastNoticeAt;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        seenResetKey = new NamespacedKey(this, "seen_reset");
        dataFile = new File(getDataFolder(), "data.yml");
        YamlConfiguration data = SafeYaml.load(dataFile, getLogger());
        lastReset = data.getLong("last-reset", 0L);
        lastNotice = data.getString("last-notice", "");
        getServer().getPluginManager().registerEvents(this, this);
        if (getServer().getPluginManager().isPluginEnabled("zAuctionHouse")) {
            getServer().getPluginManager().registerEvents(new AuctionBulk(this), this);
        }
        Bukkit.getScheduler().runTaskTimer(this, this::tickReset, 20L * 30, 20L * 20);
    }

    // ------------------------------------------------------------------ 工具

    private String msg(String key) {
        FileConfiguration c = getConfig();
        return color(c.getString("messages.prefix", "") + c.getString("messages." + key, key));
    }

    private static String color(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }

    private boolean isResource(World w) {
        return w != null && w.getName().startsWith(getConfig().getString("resource-prefix", "ziyuan"));
    }

    private Location mainSpawn() {
        World w = Bukkit.getWorld(getConfig().getString("main-world", "zhucheng"));
        if (w == null) w = Bukkit.getWorlds().get(0);
        return w.getSpawnLocation();
    }

    private Location parseLoc(String s) {
        if (s == null) return null;
        String[] p = s.split(",");
        if (p.length < 4) return null;
        World w = Bukkit.getWorld(p[0].trim());
        if (w == null) return null;
        float yaw = p.length > 4 ? Float.parseFloat(p[4].trim()) : 0f;
        float pitch = p.length > 5 ? Float.parseFloat(p[5].trim()) : 0f;
        return new Location(w, Double.parseDouble(p[1].trim()), Double.parseDouble(p[2].trim()),
                Double.parseDouble(p[3].trim()), yaw, pitch);
    }

    // ------------------------------------------------------------------ PVP

    private boolean inArena(Location l) {
        ConfigurationSection a = getConfig().getConfigurationSection("pvp-arena");
        if (a == null || l.getWorld() == null || !l.getWorld().getName().equals(a.getString("world"))) return false;
        List<Integer> mn = a.getIntegerList("min"), mx = a.getIntegerList("max");
        if (mn.size() < 3 || mx.size() < 3) return false;
        return l.getX() >= mn.get(0) && l.getX() < mx.get(0) + 1
                && l.getY() >= mn.get(1) && l.getY() < mx.get(1) + 1
                && l.getZ() >= mn.get(2) && l.getZ() < mx.get(2) + 1;
    }

    private Player attackerOf(Entity damager) {
        if (damager instanceof Player p) return p;
        if (damager instanceof Projectile pr) {
            ProjectileSource s = pr.getShooter();
            if (s instanceof Player p) return p;
        }
        if (damager instanceof TNTPrimed t && t.getSource() instanceof Player p) return p;
        if (damager instanceof AreaEffectCloud c && c.getSource() instanceof Player p) return p;
        return null;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPvp(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player victim)) return;
        Player att = attackerOf(e.getDamager());
        if (att == null || att.equals(victim)) return;
        if (inArena(victim.getLocation()) && inArena(att.getLocation())) {
            long now = System.currentTimeMillis();
            fighting.put(victim.getUniqueId(), now);
            fighting.put(att.getUniqueId(), now);
            return;
        }
        e.setCancelled(true);
        att.sendActionBar(color(getConfig().getString("messages.pvp-denied", "")));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSplash(PotionSplashEvent e) {
        if (!(e.getEntity().getShooter() instanceof Player att)) return;
        for (var le : e.getAffectedEntities()) {
            if (le instanceof Player v && !v.equals(att)
                    && !(inArena(v.getLocation()) && inArena(att.getLocation()))) {
                e.setIntensity(le, 0);
            }
        }
    }

    /** 刚打过架还要等几秒才能传送；0 = 可以走。 */
    private long fightLeft(Player p) {
        Long t = fighting.get(p.getUniqueId());
        if (t == null || !inArena(p.getLocation())) return 0;
        long left = t + getConfig().getLong("pvp-arena.no-teleport-seconds", 10) * 1000L - System.currentTimeMillis();
        return left <= 0 ? 0 : (left + 999) / 1000;
    }

    /** 演武场打架时不能用指令或菜单传送出去；走出去、末影珍珠、死亡复活不受影响。 */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onEscape(PlayerTeleportEvent e) {
        if (e.getCause() != PlayerTeleportEvent.TeleportCause.COMMAND
                && e.getCause() != PlayerTeleportEvent.TeleportCause.PLUGIN) return;
        if (inArena(e.getTo())) return;
        long left = fightLeft(e.getPlayer());
        if (left > 0) {
            e.setCancelled(true);
            e.getPlayer().sendMessage(msg("fight-no-teleport").replace("{s}", String.valueOf(left)));
        }
    }

    /**
     * 菜单、公会、公路这些不是 Essentials 自己的传送，Essentials 不记返回点，/back 就回不去。这里补记。
     * 不直接开 Essentials 的 register-back-in-listener：那样闪现、电梯、塔里换房间也会盖掉返回点，还能用 /back 钻回塔里。
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onLeaveForBack(PlayerTeleportEvent e) {
        if (e.getCause() != PlayerTeleportEvent.TeleportCause.COMMAND
                && e.getCause() != PlayerTeleportEvent.TeleportCause.PLUGIN) return;
        Location from = e.getFrom(), to = e.getTo();
        if (from.getWorld() == null || !getConfig().getStringList("back.worlds").contains(from.getWorld().getName())) return;
        double min = getConfig().getDouble("back.min-distance", 100);
        if (from.getWorld().equals(to.getWorld()) && from.distanceSquared(to) < min * min) return;
        if (!Bukkit.getPluginManager().isPluginEnabled("Essentials")) return;
        EssBack.set(e.getPlayer(), from.clone());
    }

    // 主城：别把田踩坏
    @EventHandler(ignoreCancelled = true)
    public void onTrample(PlayerInteractEvent e) {
        if (e.getAction() == Action.PHYSICAL && e.getClickedBlock() != null
                && e.getClickedBlock().getType() == Material.FARMLAND
                && e.getPlayer().getWorld().getName().equals(getConfig().getString("main-world", "zhucheng"))) {
            e.setCancelled(true);
        }
    }

    // ------------------------------------------------------------------ 复活

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onRespawn(PlayerRespawnEvent e) {
        Player p = e.getPlayer();
        World died = p.getWorld();
        boolean bed = e.isBedSpawn() || e.isAnchorSpawn();
        World target = e.getRespawnLocation().getWorld();
        if (isResource(died)) {
            if (bed && isResource(target)) return;
            e.setRespawnLocation(mainSpawn());
            Bukkit.getScheduler().runTaskLater(this, () -> p.sendMessage(msg("respawn-main")), 5L);
            return;
        }
        List<String> bedWorlds = getConfig().getStringList("bed-worlds");
        if (bed && target != null && bedWorlds.contains(target.getName())) return;
        e.setRespawnLocation(mainSpawn());
    }

    // ------------------------------------------------------------------ 随机传送

    private void rtp(Player p) {
        ConfigurationSection c = getConfig().getConfigurationSection("rtp");
        World w = Bukkit.getWorld(c.getString("world", "ziyuan"));
        if (w == null) { p.sendMessage(msg("rtp-failed")); return; }
        long fight = fightLeft(p);
        if (fight > 0) { p.sendMessage(msg("fight-no-teleport").replace("{s}", String.valueOf(fight))); return; }
        long now = System.currentTimeMillis();
        long until = rtpCooldown.getOrDefault(p.getUniqueId(), 0L);
        if (until > now && !p.hasPermission("sgsurv.rtp.bypass")) {
            p.sendMessage(msg("rtp-cooldown").replace("{s}", String.valueOf((until - now + 999) / 1000)));
            return;
        }
        if (!rtpBusy.add(p.getUniqueId())) return;
        p.sendMessage(msg("rtp-searching"));
        tryRtp(p, w, c.getInt("min", 1000), c.getInt("max", 20000), c.getInt("tries", 12));
    }

    private void tryRtp(Player p, World w, int min, int max, int left) {
        if (left <= 0 || !p.isOnline()) {
            rtpBusy.remove(p.getUniqueId());
            if (p.isOnline()) p.sendMessage(msg("rtp-failed"));
            return;
        }
        ThreadLocalRandom r = ThreadLocalRandom.current();
        double ang = r.nextDouble(Math.PI * 2);
        double dist = Math.sqrt(r.nextDouble((double) min * min, (double) max * max));
        Location c = w.getSpawnLocation();
        int x = (int) Math.floor(c.getX() + Math.cos(ang) * dist);
        int z = (int) Math.floor(c.getZ() + Math.sin(ang) * dist);
        w.getChunkAtAsync(x >> 4, z >> 4).thenAccept(chunk -> {
            int y = w.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
            Block ground = w.getBlockAt(x, y, z);
            Material m = ground.getType();
            boolean ok = m.isSolid() && m != Material.MAGMA_BLOCK && m != Material.CACTUS
                    && !m.name().contains("LEAVES") && m != Material.POWDER_SNOW
                    && ground.getRelative(0, 1, 0).isPassable() && !ground.getRelative(0, 1, 0).isLiquid()
                    && ground.getRelative(0, 2, 0).isPassable() && !ground.getRelative(0, 2, 0).isLiquid()
                    && y > w.getMinHeight() + 5;
            if (!ok) { tryRtp(p, w, min, max, left - 1); return; }
            Location dest = new Location(w, x + 0.5, y + 1, z + 0.5, p.getLocation().getYaw(), 0f);
            p.teleportAsync(dest).thenAccept(done -> {
                rtpBusy.remove(p.getUniqueId());
                if (Boolean.TRUE.equals(done)) {
                    rtpCooldown.put(p.getUniqueId(), System.currentTimeMillis()
                            + getConfig().getLong("rtp.cooldown-seconds", 300) * 1000L);
                    p.sendMessage(msg("rtp-done").replace("{x}", String.valueOf(x)).replace("{z}", String.valueOf(z)));
                }
            });
        }).exceptionally(ex -> { rtpBusy.remove(p.getUniqueId()); return null; });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        rtpBusy.remove(e.getPlayer().getUniqueId());
        fighting.remove(e.getPlayer().getUniqueId());
    }

    // ------------------------------------------------------------------ 资源世界重置

    private ZonedDateTime lastDue(ZonedDateTime now) {
        ConfigurationSection c = getConfig().getConfigurationSection("reset");
        LocalDate anchor = LocalDate.parse(c.getString("anchor-date", "2026-12-14"));
        ZonedDateTime t = anchor.atTime(c.getInt("hour", 4), 0).atZone(now.getZone());
        int days = Math.max(1, c.getInt("interval-days", 14));
        if (now.isBefore(t)) return null;
        long n = java.time.Duration.between(t, now).toDays() / days;
        ZonedDateTime due = t.plusDays(n * days);
        if (due.isAfter(now)) due = due.minusDays(days);
        return due;
    }

    private ZonedDateTime nextDue(ZonedDateTime now) {
        ConfigurationSection c = getConfig().getConfigurationSection("reset");
        int days = Math.max(1, c.getInt("interval-days", 14));
        ZonedDateTime last = lastDue(now);
        if (last == null) {
            LocalDate anchor = LocalDate.parse(c.getString("anchor-date", "2026-12-14"));
            return anchor.atTime(c.getInt("hour", 4), 0).atZone(now.getZone());
        }
        return last.plusDays(days);
    }

    private void tickReset() {
        ConfigurationSection c = getConfig().getConfigurationSection("reset");
        if (c == null || !c.getBoolean("enabled", false)) return;
        ZonedDateTime now = ZonedDateTime.now(ZoneId.of(c.getString("timezone", "Asia/Shanghai")));
        ZonedDateTime due = lastDue(now);
        if (due != null && due.toInstant().toEpochMilli() > lastReset) {
            long late = now.toInstant().toEpochMilli() - due.toInstant().toEpochMilli();
            if (late < 6L * 3600 * 1000) {
                doReset();
            } else {
                // 服务器在重置时间没开、晚了太久：不突然重置，记成已重置，等下一期
                saveLastReset(due.toInstant().toEpochMilli());
                getLogger().info("错过了资源世界重置时间 " + due + "，顺延到下一期");
            }
            return;
        }
        ZonedDateTime next = nextDue(now);
        long mins = (long) Math.ceil(java.time.Duration.between(now, next).toSeconds() / 60.0);
        long key = next.toInstant().toEpochMilli();
        for (int w : c.getIntegerList("warn-minutes")) {
            if (mins == w && !(lastWarnFor == key && lastWarnMinute == w)) {
                lastWarnFor = key; lastWarnMinute = w;
                Bukkit.broadcastMessage(msg("reset-warn").replace("{m}", String.valueOf(w)));
            }
        }
        dayNotice(c, now, next);
    }

    /** 提前几天的公告：那天 notice-hour 点发一次。那时没人在线或服务器没开，之后有人在线时补发。 */
    private void dayNotice(ConfigurationSection c, ZonedDateTime now, ZonedDateTime next) {
        int due = -1;
        for (int d : c.getIntegerList("notice-days")) {
            ZonedDateTime at = next.toLocalDate().minusDays(d).atTime(c.getInt("notice-hour", 20), 0).atZone(now.getZone());
            if (!now.isBefore(at) && at.isBefore(next) && (due < 0 || d < due)) due = d;
        }
        String key = next.toInstant().toEpochMilli() + ":" + due;
        if (due < 0 || key.equals(lastNotice) || Bukkit.getOnlinePlayers().isEmpty()) return;
        lastNotice = key;
        lastNoticeAt = System.currentTimeMillis();
        save("last-notice", key);
        Bukkit.broadcastMessage(resetText(now, next));
    }

    /** 「资源世界将在 12 月 28 日（周一）凌晨 4 点重置」。 */
    private String resetText(ZonedDateTime now, ZonedDateTime next) {
        long days = ChronoUnit.DAYS.between(now.toLocalDate(), next.toLocalDate());
        String when = days == 0 ? "今天" : days == 1 ? "明天"
                : next.getMonthValue() + " 月 " + next.getDayOfMonth() + " 日（周" + "一二三四五六日".charAt(next.getDayOfWeek().getValue() - 1) + "）";
        int h = next.getHour();
        String hour = h < 6 ? "凌晨 " + h : h < 12 ? "早上 " + h : h == 12 ? "中午 12" : h < 18 ? "下午 " + (h - 12) : "晚上 " + (h - 12);
        return msg("reset-notice").replace("{when}", when + hour + " 点");
    }

    private void saveLastReset(long t) {
        lastReset = t;
        save("last-reset", t);
    }

    private void save(String key, Object value) {
        YamlConfiguration y = SafeYaml.load(dataFile, getLogger());
        y.set(key, value);
        try { SafeYaml.save(y, dataFile); } catch (IOException ex) { getLogger().warning("data.yml 保存失败: " + ex.getMessage()); }
    }

    private void doReset() {
        ConfigurationSection c = getConfig().getConfigurationSection("reset");
        saveLastReset(System.currentTimeMillis());
        Location spawn = mainSpawn();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (isResource(p.getWorld())) {
                p.teleport(spawn);
                p.sendMessage(msg("reset-kicked"));
            }
            p.getPersistentDataContainer().set(seenResetKey, PersistentDataType.LONG, lastReset);
        }
        List<String> cmds = new ArrayList<>();
        for (String w : c.getStringList("worlds")) {
            for (String cmd : c.getStringList("commands")) cmds.add(cmd.replace("{world}", w));
        }
        getLogger().info("开始重置资源世界：" + cmds);
        runChain(cmds, 0);
    }

    private void runChain(List<String> cmds, int i) {
        if (i >= cmds.size()) {
            Bukkit.broadcastMessage(msg("reset-done"));
            getLogger().info("资源世界重置完成");
            return;
        }
        try {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmds.get(i));
        } catch (Exception ex) {
            getLogger().warning("执行失败 " + cmds.get(i) + ": " + ex);
        }
        Bukkit.getScheduler().runTaskLater(this, () -> runChain(cmds, i + 1), 40L);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        Long seen = p.getPersistentDataContainer().get(seenResetKey, PersistentDataType.LONG);
        p.getPersistentDataContainer().set(seenResetKey, PersistentDataType.LONG, lastReset);
        if (lastReset > 0 && (seen == null || seen < lastReset) && isResource(p.getWorld())) {
            Bukkit.getScheduler().runTaskLater(this, () -> {
                if (p.isOnline() && isResource(p.getWorld())) {
                    p.teleport(mainSpawn());
                    p.sendMessage(msg("reset-kicked"));
                }
            }, 10L);
        }
        Bukkit.getScheduler().runTaskLater(this, () -> joinNotice(p), 100L);
    }

    /** 快重置了：进服时单独说一声。 */
    private void joinNotice(Player p) {
        ConfigurationSection c = getConfig().getConfigurationSection("reset");
        if (!p.isOnline() || c == null || !c.getBoolean("enabled", false)) return;
        if (System.currentTimeMillis() - lastNoticeAt < 60_000L) return;   // 全服公告刚发过
        ZonedDateTime now = ZonedDateTime.now(ZoneId.of(c.getString("timezone", "Asia/Shanghai")));
        ZonedDateTime next = nextDue(now);
        if (ChronoUnit.DAYS.between(now.toLocalDate(), next.toLocalDate()) <= c.getInt("join-notice-days", 0)) {
            p.sendMessage(resetText(now, next));
        }
    }

    // ------------------------------------------------------------------ 指令

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] args) {
        String name = cmd.getName().toLowerCase();
        if (name.equals("sgsurv")) {
            String sub = args.length > 0 ? args[0].toLowerCase() : "";
            switch (sub) {
                case "reload" -> { reloadConfig(); s.sendMessage(color("&a[SG-Surv] 已重载")); }
                case "reset" -> {
                    if (args.length < 2 || !args[1].equalsIgnoreCase("confirm")) {
                        s.sendMessage(color("&c马上重置资源世界？输入 &e/sgsurv reset confirm"));
                    } else doReset();
                }
                default -> {
                    ZonedDateTime now = ZonedDateTime.now(ZoneId.of(getConfig().getString("reset.timezone", "Asia/Shanghai")));
                    s.sendMessage(color("&a[SG-Surv] &f下次资源世界重置：&e" + nextDue(now).toLocalDateTime()
                            + " &7| 上次：" + (lastReset == 0 ? "无" : new java.util.Date(lastReset))));
                    s.sendMessage(color("&7/sgsurv reload | reset confirm"));
                }
            }
            return true;
        }
        if (!(s instanceof Player p)) { s.sendMessage("只有玩家能用"); return true; }
        switch (name) {
            case "rtp" -> rtp(p);
            case "jianzhu", "yanwu" -> {
                Location l = parseLoc(getConfig().getString("warps." + name));
                if (l == null) { p.sendMessage(color("&c传送点 " + name + " 没设置好")); return true; }
                p.teleportAsync(l).thenAccept(ok -> { if (Boolean.TRUE.equals(ok)) p.sendMessage(msg("warp-done")); });
            }
            default -> { return false; }
        }
        return true;
    }
}
