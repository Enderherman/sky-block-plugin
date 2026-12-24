package pw.mc1800.sg.guild;

import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.Material;
import org.bukkit.block.data.Ageable;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityBreedEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.Plugin;
import pw.mc1800.sg.common.lang.Messages;
import pw.mc1800.sg.guild.model.Guild;
import pw.mc1800.sg.guild.model.Member;

import java.io.File;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 公会周目标、对抗周、一起打世界 BOSS 的资金奖励，以及公会宴和当天在线时间的存盘（1.2.0）。
 * 别的插件用控制台指令「sgguild activity 玩家 类型 数量」报进度；尖塔打怪、钓鱼、挖矿、收割、繁殖由本类自己听事件。
 * 数据在 weekly.yml，全部在主线程读写。
 */
final class GuildWeekly implements Listener {

    static final String BOSS = "worldboss";

    /** 一种周目标。per = 每个活跃成员要出多少；plugin/minVersion = 要这个版本以上的插件才会报进度。 */
    record Goal(String type, String name, String icon, int per, String unit, String hint, String plugin, String minVersion) {
    }

    /** config.yml 的 weekly 段。 */
    record Config(boolean enabled, ZoneId zone, int resetHour, int draw, int minActive, int activeDays, double funds,
                  double share, List<String> commands, String rewardText, Map<String, Goal> goals,
                  Set<String> killWorlds, Set<Material> mineBlocks, double bossFunds, int bossMembers,
                  boolean rivalry, int rivalryMin, String title) {

        static Config load(FileConfiguration c) {
            Map<String, Goal> goals = new LinkedHashMap<>();
            ConfigurationSection s = c.getConfigurationSection("weekly.goals");
            if (s != null) {
                for (String k : s.getKeys(false)) {
                    ConfigurationSection g = s.getConfigurationSection(k);
                    if (g != null && g.getInt("per") > 0) {
                        goals.put(k, new Goal(k, g.getString("name", k), g.getString("icon", "PAPER"), g.getInt("per"),
                                g.getString("unit", ""), g.getString("hint", ""), g.getString("plugin", ""), g.getString("min-version", "")));
                    }
                }
            }
            return new Config(c.getBoolean("weekly.enabled", false), ZoneId.of(c.getString("weekly.zone", "Asia/Shanghai")),
                    c.getInt("weekly.reset-hour", 4), c.getInt("weekly.draw", 3), Math.max(1, c.getInt("weekly.min-active", 2)),
                    c.getInt("weekly.active-days", 7), c.getDouble("weekly.reward.funds", 5000),
                    c.getDouble("weekly.reward.share", 0.1), List.copyOf(c.getStringList("weekly.reward.commands")),
                    c.getString("weekly.reward.text", ""), goals, Set.copyOf(c.getStringList("weekly.kill-worlds")),
                    mineBlocks(c),
                    c.getDouble("weekly.world-boss.funds", 1000), c.getInt("weekly.world-boss.min-members", 2),
                    c.getBoolean("weekly.rivalry.enabled", true), Math.max(2, c.getInt("weekly.rivalry.min-guilds", 2)),
                    c.getString("weekly.rivalry.title", ""));
        }

        private static Set<Material> mineBlocks(FileConfiguration c) {
            Set<Material> r = EnumSet.noneOf(Material.class);
            for (String s : c.getStringList("weekly.mine-blocks")) {
                Material m = Material.matchMaterial(s);
                if (m != null) {
                    r.add(m);
                }
            }
            return r;
        }
    }

    /** 一个公会这一周的进度。 */
    static final class Week {
        final Map<String, Integer> targets = new LinkedHashMap<>();
        final Set<String> done = new HashSet<>();
        final Map<String, Map<UUID, Integer>> parts = new HashMap<>();

        int total(String type) {
            return parts.getOrDefault(type, Map.of()).values().stream().mapToInt(Integer::intValue).sum();
        }
    }

    private final GuildPlugin plugin;
    private final File file;
    private String weekId = "";
    private final List<String> goals = new ArrayList<>();
    private final Map<Integer, Week> weeks = new HashMap<>();
    /** 这周每人已经拿过哪几个目标的个人奖励：换公会也不能拿第二份。 */
    private final Map<UUID, Set<String>> rewarded = new HashMap<>();
    /** 完成时不在线，下次进服补发的份数。 */
    private final Map<UUID, Integer> pending = new HashMap<>();
    private final Map<Integer, Long> banquets = new HashMap<>();
    private String onlineDay = "";
    private final Map<UUID, Integer> onlineMinutes = new HashMap<>();
    /** 今天在任意公会签过到的人。 */
    private final Set<UUID> signed = new HashSet<>();
    private String championName = "";
    private final List<String> championMembers = new ArrayList<>();
    /** 刚打完世界 BOSS、正在凑人数的公会。 */
    private final Map<Integer, Set<UUID>> bossTeams = new HashMap<>();
    private boolean started;
    private boolean dirty;

    GuildWeekly(GuildPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "weekly.yml");
        load();
    }

    Config cfg() {
        return plugin.weeklyConfig();
    }

    // ---------- 换周 ----------

    /** 所有插件都启用以后才开始抽目标，不然查不到别的插件的版本。 */
    void start() {
        started = true;
        tickMinute();
    }

    private void rollDay() {
        String today = LocalDate.now().toString();
        if (!today.equals(onlineDay)) {
            onlineDay = today;
            onlineMinutes.clear();
            signed.clear();
        }
    }

    void tickMinute() {
        rollDay();
        for (Player p : Bukkit.getOnlinePlayers()) {
            onlineMinutes.merge(p.getUniqueId(), 1, Integer::sum);
            dirty = true;
        }
        banquets.values().removeIf(t -> t < System.currentTimeMillis());
        if (started && cfg().enabled()) {
            String now = currentWeek();
            if (!now.equals(weekId)) {
                if (!weekId.isEmpty()) {
                    settle();
                }
                newWeek(now);
            }
        }
        save(false);
    }

    private String currentWeek() {
        return weekOf(ZonedDateTime.now(cfg().zone()), cfg().resetHour()).toString();
    }

    /** 这个时刻属于哪一周：周一 resetHour 点换周，返回那个周一。 */
    static LocalDate weekOf(ZonedDateTime t, int resetHour) {
        return t.minusHours(resetHour).toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    private void newWeek(String id) {
        List<String> pool = new ArrayList<>(cfg().goals().values().stream().filter(GuildWeekly::available).map(Goal::type).toList());
        Set<String> last = new HashSet<>(goals);
        Collections.shuffle(pool);
        pool.sort(Comparator.comparing(last::contains)); // 上周出过的排后面
        weekId = id;
        goals.clear();
        goals.addAll(pool.subList(0, Math.min(cfg().draw(), pool.size())));
        weeks.clear();
        rewarded.clear();
        for (Guild g : plugin.manager().guilds()) {
            week(g);
            plugin.service().notifyGuild(g, "weekly.new");
        }
        plugin.getLogger().info("公会周目标换新：" + id + " " + goals);
        save(true);
    }

    private static boolean available(Goal g) {
        if (g.plugin().isEmpty()) {
            return true;
        }
        Plugin p = Bukkit.getPluginManager().getPlugin(g.plugin());
        return p != null && p.isEnabled() && atLeast(p.getPluginMeta().getVersion(), g.minVersion());
    }

    /** 版本号 a >= b，只比数字段。 */
    static boolean atLeast(String a, String b) {
        String[] x = a.split("[^0-9]+");
        String[] y = b.split("[^0-9]+");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int m = i < x.length && !x[i].isEmpty() ? Integer.parseInt(x[i]) : 0;
            int n = i < y.length && !y[i].isEmpty() ? Integer.parseInt(y[i]) : 0;
            if (m != n) {
                return m > n;
            }
        }
        return true;
    }

    /** 这个公会本周的进度；第一次用到时按现在的活跃人数定目标。 */
    Week week(Guild g) {
        return weeks.computeIfAbsent(g.id(), k -> {
            Week w = new Week();
            int n = Math.max(cfg().minActive(), active(g));
            for (String t : goals) {
                Goal goal = cfg().goals().get(t);
                if (goal != null) {
                    w.targets.put(t, goal.per() * n);
                }
            }
            dirty = true;
            return w;
        });
    }

    private int active(Guild g) {
        LocalDate from = LocalDate.now().minusDays(cfg().activeDays());
        return (int) g.members().values().stream().filter(m -> m.lastSignin() != null && !m.lastSignin().isBefore(from)).count();
    }

    // ---------- 进度 ----------

    /** 控制台指令入口。 */
    void activity(CommandSender to, String name, String type, int n) {
        Player p = Bukkit.getPlayerExact(name);
        Member m = p != null ? plugin.manager().member(p.getUniqueId()) : null;
        if (m == null) {
            for (Guild g : plugin.manager().guilds()) {
                for (Member x : g.members().values()) {
                    if (x.name().equalsIgnoreCase(name)) {
                        m = x;
                    }
                }
            }
        }
        if (m != null) {
            add(m, type, n);
        }
    }

    void add(Member m, String type, int n) {
        Guild g = plugin.manager().guild(m.guildId());
        if (g == null || !cfg().enabled() || n <= 0) {
            return;
        }
        if (type.equals(BOSS)) {
            boss(g, m);
        }
        Week w = week(g);
        Integer target = w.targets.get(type);
        if (target == null) {
            return;
        }
        w.parts.computeIfAbsent(type, k -> new HashMap<>()).merge(m.uuid(), n, Integer::sum);
        dirty = true;
        if (w.total(type) >= target && w.done.add(type)) {
            complete(g, w, type, target);
        }
    }

    private void complete(Guild g, Week w, String type, int target) {
        List<Player> online = new ArrayList<>();
        for (Map.Entry<UUID, Integer> e : w.parts.get(type).entrySet()) {
            UUID id = e.getKey();
            if (e.getValue() < target * cfg().share() || !g.members().containsKey(id)
                    || !rewarded.computeIfAbsent(id, k -> new HashSet<>()).add(type)) {
                continue;
            }
            Player p = Bukkit.getPlayer(id);
            if (p != null) {
                online.add(p);
            } else {
                pending.merge(id, 1, Integer::sum);
            }
        }
        save(true); // 先存盘再发奖，崩服也不会重复发
        plugin.service().systemFunds(g, cfg().funds(), "weekly", type);
        plugin.service().notifyGuild(g, "weekly.done", Messages.text("goal", cfg().goals().get(type).name()),
                Messages.text("funds", plugin.economy().format(cfg().funds())));
        online.forEach(p -> reward(p, 1));
    }

    private void reward(Player p, int times) {
        for (int i = 0; i < times; i++) {
            for (String c : cfg().commands()) {
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), c.replace("{player}", p.getName()));
            }
        }
        plugin.messages().send(p, "weekly.reward", Messages.text("reward", cfg().rewardText()), Messages.text("times", times));
    }

    /** 同一场世界 BOSS 的参与者在同一刻报上来，等 5 秒凑齐再看有几个人。 */
    private void boss(Guild g, Member m) {
        Set<UUID> team = bossTeams.get(g.id());
        if (team != null) {
            team.add(m.uuid());
            return;
        }
        bossTeams.put(g.id(), new HashSet<>(Set.of(m.uuid())));
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            Set<UUID> t = bossTeams.remove(g.id());
            if (t != null && t.size() >= cfg().bossMembers() && cfg().bossFunds() > 0) {
                plugin.service().systemFunds(g, cfg().bossFunds(), "worldboss", t.size() + " 人");
                plugin.service().notifyGuild(g, "weekly.boss", Messages.text("count", t.size()),
                        Messages.text("funds", plugin.economy().format(cfg().bossFunds())));
            }
        }, 100L);
    }

    // ---------- 对抗周 ----------

    /**
     * 公会分：每个人每个目标完成自己那份 = 100 分（最多算两倍），取前三名平均；
     * 不到两个人出力的按两个人平均，人多的不占便宜。
     */
    int score(Guild g) {
        Week w = weeks.get(g.id());
        if (w == null) {
            return 0;
        }
        Map<UUID, Double> each = new HashMap<>();
        for (String t : w.targets.keySet()) {
            Goal goal = cfg().goals().get(t);
            if (goal != null) {
                w.parts.getOrDefault(t, Map.of()).forEach((id, n) -> {
                    if (g.members().containsKey(id)) {
                        each.merge(id, Math.min(2.0, n / (double) goal.per()) * 100, Double::sum);
                    }
                });
            }
        }
        return average(each.values().stream().toList());
    }

    static int average(List<Double> scores) {
        double sum = scores.stream().sorted(Comparator.reverseOrder()).limit(3).mapToDouble(Double::doubleValue).sum();
        return (int) Math.round(sum / Math.max(2, Math.min(3, scores.size())));
    }

    /** 本周有得分的公会，分高的在前。 */
    List<Guild> ranking() {
        return plugin.manager().guilds().stream().filter(g -> score(g) > 0)
                .sorted(Comparator.comparingInt((Guild g) -> score(g)).reversed()).toList();
    }

    private void settle() {
        if (!cfg().rivalry()) {
            return;
        }
        List<Guild> rank = ranking();
        List<String> old = List.copyOf(championMembers);
        championMembers.clear();
        championName = "";
        if (rank.size() >= cfg().rivalryMin()) {
            Guild best = rank.getFirst();
            championName = best.name();
            Set<UUID> helped = new HashSet<>();
            weeks.get(best.id()).parts.values().forEach(x -> helped.addAll(x.keySet()));
            best.members().values().stream().filter(m -> helped.contains(m.uuid())).forEach(m -> championMembers.add(m.name()));
            Bukkit.broadcast(plugin.messages().get("weekly.champion", Messages.text("name", best.name()),
                    Messages.text("score", score(best)), Messages.text("second", rank.get(1).name()),
                    Messages.text("second_score", score(rank.get(1)))));
        }
        if (cfg().title().isEmpty() || !Bukkit.getPluginManager().isPluginEnabled("SG-Title")) {
            return;
        }
        old.stream().filter(n -> !championMembers.contains(n)).forEach(n -> title("take", n));
        championMembers.stream().filter(n -> !old.contains(n)).forEach(n -> title("give", n));
    }

    private void title(String op, String name) {
        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "sgtitle " + op + " " + name + " " + cfg().title());
    }

    String championName() {
        return championName;
    }

    List<String> goals() {
        return goals;
    }

    // ---------- 公会宴、在线时间 ----------

    long banquetUntil(int guildId) {
        return banquets.getOrDefault(guildId, 0L);
    }

    void banquet(int guildId, long until) {
        banquets.put(guildId, until);
        save(true);
    }

    boolean signedToday(UUID id) {
        rollDay();
        return signed.contains(id);
    }

    void signed(UUID id, boolean yes) {
        rollDay();
        if (yes ? signed.add(id) : signed.remove(id)) {
            save(true);
        }
    }

    int onlineMinutes(UUID id) {
        return LocalDate.now().toString().equals(onlineDay) ? onlineMinutes.getOrDefault(id, 0) : 0;
    }

    // ---------- 事件 ----------

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onKill(EntityDeathEvent e) {
        Player p = e.getEntity().getKiller();
        if (p != null && e.getEntity() instanceof Enemy && cfg().killWorlds().contains(e.getEntity().getWorld().getName())) {
            count(p, "ta");
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFish(PlayerFishEvent e) {
        if (e.getState() == PlayerFishEvent.State.CAUGHT_FISH) {
            count(e.getPlayer(), "diaoyu");
        }
    }

    /** kuang = 挖 mine-blocks 里的方块；shouge = 收成熟的庄稼。 */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (cfg().mineBlocks().contains(e.getBlock().getType())) {
            count(e.getPlayer(), "kuang");
        } else if (e.getBlock().getBlockData() instanceof Ageable a && a.getMaximumAge() < 15 && a.getAge() == a.getMaximumAge()) {
            count(e.getPlayer(), "shouge"); // 上限 15 的是甘蔗、仙人掌这些，年龄不代表成熟
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreed(EntityBreedEvent e) {
        if (e.getBreeder() instanceof Player p) {
            count(p, "fanzhi");
        }
    }

    private void count(Player p, String type) {
        Member m = plugin.manager().member(p.getUniqueId());
        if (m != null) {
            add(m, type, 1);
        }
    }

    /** 离线时完成的目标，进服 5 秒后补发。 */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        if (!pending.containsKey(p.getUniqueId())) {
            return;
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            Integer n = p.isOnline() ? pending.remove(p.getUniqueId()) : null;
            if (n != null) {
                save(true);
                reward(p, n);
            }
        }, 100L);
    }

    // ---------- 存盘 ----------

    private void load() {
        if (!file.exists()) {
            return;
        }
        YamlConfiguration y = new YamlConfiguration();
        try {
            y.load(file);
        } catch (Exception e) {
            File bad = new File(file.getParentFile(), "weekly-broken-" + System.currentTimeMillis() + ".yml");
            plugin.getLogger().severe("weekly.yml 读不了，改名为 " + bad.getName() + "，本周进度从零开始：" + e);
            file.renameTo(bad);
            return;
        }
        weekId = y.getString("week", "");
        goals.addAll(y.getStringList("goals"));
        championName = y.getString("champion.name", "");
        championMembers.addAll(y.getStringList("champion.members"));
        onlineDay = y.getString("online.day", "");
        y.getStringList("online.signed").forEach(k -> signed.add(UUID.fromString(k)));
        each(y, "online.minutes", (k, s) -> onlineMinutes.put(UUID.fromString(k), s.getInt(k)));
        each(y, "pending", (k, s) -> pending.put(UUID.fromString(k), s.getInt(k)));
        each(y, "rewarded", (k, s) -> rewarded.put(UUID.fromString(k), new HashSet<>(s.getStringList(k))));
        each(y, "banquets", (k, s) -> banquets.put(Integer.parseInt(k), s.getLong(k)));
        each(y, "guilds", (k, s) -> {
            Week w = new Week();
            each(s, k + ".targets", (t, x) -> w.targets.put(t, x.getInt(t)));
            w.done.addAll(s.getStringList(k + ".done"));
            each(s, k + ".parts", (t, x) -> {
                Map<UUID, Integer> m = new HashMap<>();
                each(x, t, (id, v) -> m.put(UUID.fromString(id), v.getInt(id)));
                w.parts.put(t, m);
            });
            weeks.put(Integer.parseInt(k), w);
        });
    }

    private interface Entry {
        void accept(String key, ConfigurationSection section);
    }

    private static void each(ConfigurationSection root, String path, Entry fn) {
        ConfigurationSection s = root.getConfigurationSection(path);
        if (s != null) {
            s.getKeys(false).forEach(k -> fn.accept(k, s));
        }
    }

    void save(boolean force) {
        if (!force && !dirty) {
            return;
        }
        YamlConfiguration y = new YamlConfiguration();
        y.set("week", weekId);
        y.set("goals", goals);
        y.set("champion.name", championName);
        y.set("champion.members", championMembers);
        y.set("online.day", onlineDay);
        y.set("online.signed", signed.stream().map(UUID::toString).toList());
        onlineMinutes.forEach((k, v) -> y.set("online.minutes." + k, v));
        pending.forEach((k, v) -> y.set("pending." + k, v));
        rewarded.forEach((k, v) -> y.set("rewarded." + k, List.copyOf(v)));
        banquets.forEach((k, v) -> y.set("banquets." + k, v));
        weeks.forEach((id, w) -> {
            w.targets.forEach((t, n) -> y.set("guilds." + id + ".targets." + t, n));
            y.set("guilds." + id + ".done", List.copyOf(w.done));
            w.parts.forEach((t, m) -> m.forEach((u, n) -> y.set("guilds." + id + ".parts." + t + "." + u, n)));
        });
        try {
            Path tmp = file.toPath().resolveSibling("weekly.yml.tmp");
            Files.writeString(tmp, y.saveToString());
            try {
                Files.move(tmp, file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(tmp, file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
            dirty = false;
        } catch (IOException ex) {
            plugin.getLogger().severe("weekly.yml 存盘失败：" + ex);
        }
    }
}
