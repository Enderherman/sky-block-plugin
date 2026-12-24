package pw.mc1800.sg.rpg;

import io.lumine.mythic.bukkit.MythicBukkit;
import io.lumine.mythic.core.mobs.ActiveMob;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.plugin.RegisteredServiceProvider;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** 世界 BOSS：按时间表刷出，限时，死亡后按伤害排名发奖。伤害由 MobRewardListener 统计。 */
final class WorldBoss implements Listener {

    record TopReward(double gold, int rankExp, List<String> commands) {
    }

    private final RpgPlugin plugin;
    private boolean enabled;
    private String mobId = "";
    private String world = "shuaguai";
    private double x, y, z;
    private double goX, goY, goZ;
    private float goYaw;
    private List<LocalTime> times = List.of();
    private ZoneId zone = ZoneId.of("Asia/Shanghai");
    private List<Integer> announceBefore = List.of();
    private long lifetimeMillis;
    private double topMinShare, joinMinShare;
    private List<TopReward> top = List.of();
    private double joinGold;
    private int joinRankExp;
    private List<String> joinCommands = List.of();
    private Map<String, String> msg = Map.of();

    private UUID current;
    private long spawnedAt;
    /** 场地半径（区块）。整片保持加载：首领走进没加载的区块会被存盘，到点清不掉，以后又冒出来。 */
    private static final int ARENA_CHUNKS = 3;
    private final List<Chunk> tickets = new ArrayList<>();
    /** 今天已经处理过的「时间点:提前分钟」，防止重复公告/重复刷 */
    private final Set<String> done = new HashSet<>();
    private LocalDate doneDay;

    WorldBoss(RpgPlugin plugin) {
        this.plugin = plugin;
    }

    void load(ConfigurationSection c) {
        enabled = c != null && c.getBoolean("enabled", false);
        if (c == null) {
            return;
        }
        mobId = c.getString("mob", "SG_World_DuoLuo");
        world = c.getString("world", "shuaguai");
        List<Double> at = c.getDoubleList("location");
        if (at.size() >= 3) {
            x = at.get(0); y = at.get(1); z = at.get(2);
        }
        List<Double> go = c.getDoubleList("go-location");
        if (go.size() >= 3) {
            goX = go.get(0); goY = go.get(1); goZ = go.get(2);
            goYaw = go.size() > 3 ? go.get(3).floatValue() : 0f;
        }
        List<LocalTime> ts = new ArrayList<>();
        for (String s : c.getStringList("times")) {
            try {
                ts.add(LocalTime.parse(s.length() == 4 ? "0" + s : s));
            } catch (DateTimeParseException e) {
                plugin.getLogger().warning("world-boss.times 里的 " + s + " 不是 HH:mm，已跳过");
            }
        }
        times = List.copyOf(ts);
        try {
            zone = ZoneId.of(c.getString("timezone", "Asia/Shanghai"));
        } catch (RuntimeException e) {
            zone = ZoneId.of("Asia/Shanghai");
        }
        announceBefore = c.getIntegerList("announce-before-minutes");
        lifetimeMillis = c.getLong("lifetime-minutes", 15) * 60_000L;
        topMinShare = c.getDouble("top-min-share", 0.05);
        joinMinShare = c.getDouble("join-min-share", 0.02);
        List<TopReward> tr = new ArrayList<>();
        for (Map<?, ?> m : c.getMapList("top")) {
            Object g = m.get("gold");
            Object r = m.get("rank-exp");
            List<String> cmds = new ArrayList<>();
            if (m.get("commands") instanceof List<?> l) {
                for (Object o : l) {
                    cmds.add(String.valueOf(o));
                }
            }
            tr.add(new TopReward(g instanceof Number n ? n.doubleValue() : 0,
                    r instanceof Number n2 ? n2.intValue() : 0, List.copyOf(cmds)));
        }
        top = List.copyOf(tr);
        joinGold = c.getDouble("join.gold", 0);
        joinRankExp = c.getInt("join.rank-exp", 0);
        joinCommands = List.copyOf(c.getStringList("join.commands"));
        Map<String, String> ms = new LinkedHashMap<>();
        ConfigurationSection mc = c.getConfigurationSection("messages");
        if (mc != null) {
            for (String k : mc.getKeys(false)) {
                ms.put(k, mc.getString(k, ""));
            }
        }
        msg = Map.copyOf(ms);
    }

    boolean enabled() {
        return enabled;
    }

    String mobId() {
        return mobId;
    }

    boolean isCurrent(UUID entity) {
        return entity.equals(current);
    }

    List<LocalTime> times() {
        return times;
    }

    /** 每 10 秒调用一次。 */
    void tick() {
        if (!enabled) {
            return;
        }
        ZonedDateTime now = ZonedDateTime.now(zone);
        if (!now.toLocalDate().equals(doneDay)) {
            doneDay = now.toLocalDate();
            done.clear();
        }
        LocalTime t = now.toLocalTime();
        for (LocalTime at : times) {
            for (int before : announceBefore) {
                LocalTime mark = at.minusMinutes(before);
                String key = at + ":" + before;
                if (!done.contains(key) && !t.isBefore(mark) && t.isBefore(mark.plusMinutes(1))) {
                    done.add(key);
                    plugin.broadcast(msg.get("announce"), RpgPlugin.text("minutes", before));
                }
            }
            String key = at + ":spawn";
            if (!done.contains(key) && !t.isBefore(at) && t.isBefore(at.plusMinutes(1))) {
                done.add(key);
                spawn();
            }
        }
        removeStrays();
        if (current != null && System.currentTimeMillis() - spawnedAt > lifetimeMillis) {
            Entity en = Bukkit.getEntity(current);
            if (en != null) {
                en.remove();
            }
            plugin.mobRewards().forget(current);
            clear();
            plugin.broadcast(msg.get("escaped"));
        }
    }

    /** 场上只留当前这一只：以前没清掉的（区块卸载、异常关服留下的）直接移除，不算击杀、不发奖。 */
    void removeStrays() {
        if (!enabled) {
            return;
        }
        for (ActiveMob am : new ArrayList<>(MythicBukkit.inst().getMobManager().getActiveMobs())) {
            Entity en = !mobId.equals(am.getMobType()) || am.getEntity() == null ? null : am.getEntity().getBukkitEntity();
            if (en != null && en.isValid() && !en.isDead() && en.getWorld().getName().equals(world) && !isCurrent(en.getUniqueId())) {
                Location l = en.getLocation();
                plugin.getLogger().warning("世界 BOSS：清掉一只上次留下的 " + l.getBlockX() + "," + l.getBlockY() + "," + l.getBlockZ() + " " + en.getUniqueId());
                plugin.mobRewards().forget(en.getUniqueId());
                en.remove();
            }
        }
    }

    /** 旧的随区块加载回来：下一刻就清，不等 10 秒一次的检查。 */
    @EventHandler
    public void onEntitiesLoad(EntitiesLoadEvent e) {
        if (enabled && e.getWorld().getName().equals(world) && !e.getEntities().isEmpty()) {
            Bukkit.getScheduler().runTaskLater(plugin, this::removeStrays, 2L);
        }
    }

    /** 刷出世界 BOSS；已经有一只活着就不刷。返回是否刷出。 */
    boolean spawn() {
        if (current != null && Bukkit.getEntity(current) != null) {
            return false;
        }
        World w = Bukkit.getWorld(world);
        if (w == null) {
            plugin.getLogger().warning("世界 BOSS：找不到世界 " + world);
            return false;
        }
        Location loc = new Location(w, x, y, z);
        int cx = loc.getBlockX() >> 4, cz = loc.getBlockZ() >> 4;
        for (int dx = -ARENA_CHUNKS; dx <= ARENA_CHUNKS; dx++) {
            for (int dz = -ARENA_CHUNKS; dz <= ARENA_CHUNKS; dz++) {
                Chunk ch = w.getChunkAt(cx + dx, cz + dz);
                ch.addPluginChunkTicket(plugin);
                tickets.add(ch);
            }
        }
        ActiveMob am = MythicBukkit.inst().getMobManager().spawnMob(mobId, loc);
        if (am == null) {
            plugin.getLogger().warning("世界 BOSS：MythicMobs 里没有怪 " + mobId);
            clear();
            return false;
        }
        current = am.getEntity().getUniqueId();
        removeStrays();
        spawnedAt = System.currentTimeMillis();
        for (Player p : Bukkit.getOnlinePlayers()) {
            plugin.send(p, msg.get("spawned"));
        }
        return true;
    }

    void teleport(Player p) {
        World w = Bukkit.getWorld(world);
        if (w != null) {
            p.teleport(new Location(w, goX, goY, goZ, goYaw, 0f));
        }
    }

    /** BOSS 死了：按伤害排名发奖。 */
    void onDeath(Map<UUID, Double> byPlayer) {
        clear();
        if (byPlayer == null || byPlayer.isEmpty()) {
            return;
        }
        double total = byPlayer.values().stream().mapToDouble(Double::doubleValue).sum();
        List<Map.Entry<UUID, Double>> sorted = new ArrayList<>(byPlayer.entrySet());
        sorted.sort(Map.Entry.<UUID, Double>comparingByValue().reversed());
        Economy eco = economy();
        List<String> lines = new ArrayList<>();
        int place = 0;
        for (Map.Entry<UUID, Double> en : sorted) {
            double share = en.getValue() / total;
            Player p = Bukkit.getPlayer(en.getKey());
            String name = p != null ? p.getName() : Bukkit.getOfflinePlayer(en.getKey()).getName();
            double gold;
            int exp;
            List<String> cmds;
            boolean isTop = place < top.size() && share > topMinShare;
            if (isTop) {
                TopReward r = top.get(place);
                gold = r.gold();
                exp = r.rankExp();
                cmds = r.commands();
                place++;
                lines.add("第" + place + "名 " + name + "（" + Math.round(share * 100) + "%）");
            } else if (share >= joinMinShare) {
                gold = joinGold;
                exp = joinRankExp;
                cmds = joinCommands;
            } else {
                continue;
            }
            if (p == null) {
                continue; // 下线的人不发
            }
            if (gold > 0 && eco != null) {
                eco.depositPlayer(p, gold);
            }
            if (exp > 0) {
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(),
                        plugin.settings().rankCommand().replace("{player}", p.getName()).replace("{exp}", String.valueOf(exp)));
            }
            for (String cmd : cmds) {
                String line = cmd.replace("{player}", p.getName());
                if (line.startsWith("/")) {
                    line = line.substring(1);
                }
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), line);
            }
            plugin.send(p, msg.get("reward"), RpgPlugin.text("share", Math.round(share * 100)),
                    RpgPlugin.text("gold", Math.round(gold)), RpgPlugin.text("rank_exp", exp));
        }
        plugin.broadcast(msg.get("killed"), RpgPlugin.text("top", lines.isEmpty() ? "无" : String.join("  ", lines)));
    }

    private void clear() {
        current = null;
        tickets.forEach(ch -> ch.removePluginChunkTicket(plugin));
        tickets.clear();
    }

    void shutdown() {
        if (current != null) {
            Entity en = Bukkit.getEntity(current);
            if (en != null) {
                en.remove();
            }
        }
        clear();
    }

    private Economy economy() {
        try {
            RegisteredServiceProvider<Economy> rsp = Bukkit.getServicesManager().getRegistration(Economy.class);
            return rsp == null ? null : rsp.getProvider();
        } catch (NoClassDefFoundError e) {
            return null;
        }
    }
}
