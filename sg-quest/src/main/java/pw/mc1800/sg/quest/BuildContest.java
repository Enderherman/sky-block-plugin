package pw.mc1800.sg.quest;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.Sound;
import org.bukkit.Statistic;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.MemoryConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import pw.mc1800.sg.yaml.SafeYaml;

import java.io.File;
import java.io.IOException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 每周地皮评选（1.1.0 重做）。
 *
 * <ul>
 *   <li>走进别人的地皮，聊天框弹出一排 1~10 分，点一下就打完；可以改分，每周重新开始</li>
 *   <li>打分有钱：每块地皮给一次，打满几块另有奖励；打完给「去下一块」，一路逛下去</li>
 *   <li>每周一个主题，觉得切题可以投一票，票最多的拿主题奖</li>
 *   <li>综合分 = 平均分往 6 分拉一点（打分人越多拉得越少），一两个人打满分赢不了一群人打高分</li>
 *   <li>每人只算最好的一块上榜；冠军地皮休赛几周，把名次让给别人</li>
 * </ul>
 * 分数存在自己的 contest.yml，不再用 PlotSquared 的 /p rate（那条指令会转到这里）。
 */
final class BuildContest implements Listener {

    /** 一条评分。 */
    private record Vote(int score, boolean theme) {
    }

    /** 榜上的一块地皮。 */
    record Entry(String key, String id, UUID owner, double score, double avg, int raters, int themeVotes) {
    }

    private static final Set<String> PLOT_COMMANDS = Set.of("p", "plot", "plots", "ps", "p2", "plotsquared", "plotsquared:plot", "plotsquared:p");

    private final QuestPlugin pl;
    private final File file;
    private final Map<String, Map<UUID, Vote>> votes = new HashMap<>();
    /** 本周已经拿过打分钱的（玩家 → 地皮）。改分不再给。 */
    private final Map<UUID, Set<String>> paid = new HashMap<>();
    private final Map<UUID, Integer> unread = new HashMap<>();
    private final Set<UUID> muted = new HashSet<>();
    private boolean imported;
    private boolean dirty;

    private final Map<UUID, String> inPlot = new HashMap<>();
    private final Map<UUID, Long> enteredAt = new HashMap<>();
    private final Map<String, Long> prompted = new HashMap<>();
    private List<Entry> cache = List.of();
    private long cacheAt;

    BuildContest(QuestPlugin pl) {
        this.pl = pl;
        this.file = new File(pl.getDataFolder(), "contest.yml");
        load();
    }

    // ------------------------------------------------------------------ 配置与时间

    private ConfigurationSection cfg() {
        ConfigurationSection s = pl.getConfig().getConfigurationSection("build-contest");
        return s == null ? new MemoryConfiguration() : s;
    }

    boolean enabled() {
        return cfg().getBoolean("enabled", true) && Bukkit.getPluginManager().isPluginEnabled("PlotSquared");
    }

    void reload() {
        cacheAt = 0;
    }

    private String world() {
        return cfg().getString("world", "jianzhu");
    }

    private int minRaters() {
        return Math.max(1, cfg().getInt("min-raters", 2));
    }

    private ZonedDateTime now() {
        return ZonedDateTime.now(ZoneId.of(cfg().getString("zone", "Asia/Shanghai")));
    }

    /** 最近一次（≤ 现在）的结算时刻。 */
    private ZonedDateTime latestSettle() {
        DayOfWeek day = DayOfWeek.valueOf(cfg().getString("settle-day", "SUNDAY").toUpperCase(Locale.ROOT));
        LocalTime t = LocalTime.parse(cfg().getString("settle-time", "20:00"));
        ZonedDateTime n = now();
        ZonedDateTime c = n.with(TemporalAdjusters.previousOrSame(day)).with(t).withSecond(0).withNano(0);
        return c.isAfter(n) ? c.minusWeeks(1) : c;
    }

    long nextSettle() {
        return latestSettle().plusWeeks(1).toInstant().toEpochMilli();
    }

    /**
     * 本周主题：这一轮结算那天所在的月份在 month-themes 里写了，就用那个月第几个星期日对应的（不够就用最后一个）；
     * 没写的月份按第几周轮着来。重启不变；都没写就没有主题。
     */
    String theme() {
        long last = pl.state.getLong("build.last-settle", 0);
        LocalDate end = (last > 0 ? java.time.Instant.ofEpochMilli(last).atZone(now().getZone()) : latestSettle()).toLocalDate().plusWeeks(1);
        List<String> month = cfg().getStringList("month-themes." + java.time.YearMonth.from(end));
        if (!month.isEmpty()) {
            return month.get(Math.min((end.getDayOfMonth() - 1) / 7, month.size() - 1));
        }
        List<String> l = cfg().getStringList("themes");
        if (l.isEmpty()) {
            return "";
        }
        long week = pl.state.getLong("build.theme-index", 0);
        return l.get((int) Math.floorMod(week, (long) l.size()));
    }

    // ------------------------------------------------------------------ 存取

    private void load() {
        YamlConfiguration y = SafeYaml.load(file, pl.getLogger());
        imported = y.getBoolean("imported", false);
        for (Map<?, ?> m : y.getMapList("votes")) {
            try {
                votes.computeIfAbsent(String.valueOf(m.get("plot")), k -> new HashMap<>())
                        .put(UUID.fromString(String.valueOf(m.get("rater"))),
                                new Vote(((Number) m.get("score")).intValue(), Boolean.TRUE.equals(m.get("theme"))));
            } catch (RuntimeException e) {
                pl.getLogger().warning("contest.yml 里有一条评分读不了，跳过：" + m);
            }
        }
        ConfigurationSection ps = y.getConfigurationSection("paid");
        if (ps != null) {
            for (String id : ps.getKeys(false)) {
                paid.put(UUID.fromString(id), new HashSet<>(ps.getStringList(id)));
            }
        }
        ConfigurationSection us = y.getConfigurationSection("unread");
        if (us != null) {
            for (String id : us.getKeys(false)) {
                unread.put(UUID.fromString(id), us.getInt(id));
            }
        }
        for (String id : y.getStringList("muted")) {
            muted.add(UUID.fromString(id));
        }
    }

    void save() {
        if (!dirty) {
            return;
        }
        YamlConfiguration y = new YamlConfiguration();
        y.set("imported", imported);
        List<Map<String, Object>> l = new ArrayList<>();
        votes.forEach((plot, m) -> m.forEach((id, v) -> {
            Map<String, Object> o = new LinkedHashMap<>();
            o.put("plot", plot);
            o.put("rater", id.toString());
            o.put("score", v.score());
            o.put("theme", v.theme());
            l.add(o);
        }));
        y.set("votes", l);
        paid.forEach((id, s) -> y.set("paid." + id, new ArrayList<>(s)));
        unread.forEach((id, n) -> y.set("unread." + id, n));
        y.set("muted", muted.stream().map(UUID::toString).toList());
        try {
            SafeYaml.save(y, file);
            dirty = false;
        } catch (IOException e) {
            pl.getLogger().warning("contest.yml 保存失败：" + e.getMessage());
        }
    }

    // ------------------------------------------------------------------ 每分钟：结算、存盘

    void tick() {
        if (!enabled()) {
            return;
        }
        if (!imported) {
            importOld();
        }
        long latest = latestSettle().toInstant().toEpochMilli();
        long last = pl.state.getLong("build.last-settle", 0);
        if (last == 0) {
            pl.state.set("build.last-settle", latest);
            pl.saveState();
        } else if (latest > last) {
            pl.getLogger().info(settle(false));
        }
        save();
    }

    /** 升级时把本周已经用 /p rate 打的分搬过来，不让玩家白打。 */
    private void importOld() {
        try {
            int n = 0;
            for (var e : PlotHook.oldRatings(world()).entrySet()) {
                Map<UUID, Vote> m = votes.computeIfAbsent(e.getKey(), k -> new HashMap<>());
                for (var r : e.getValue().entrySet()) {
                    int score = (int) Math.max(1, Math.min(10, Math.round(r.getValue())));
                    if (m.putIfAbsent(r.getKey(), new Vote(score, false)) == null) {
                        n++;
                    }
                }
            }
            imported = true;
            dirty = true;
            cacheAt = 0;
            pl.getLogger().info("地皮评选：搬过来 " + n + " 条旧评分");
        } catch (RuntimeException | LinkageError t) {
            pl.getLogger().warning("搬旧评分失败，下一分钟再试：" + t);
        }
    }

    // ------------------------------------------------------------------ 走进地皮：弹打分条

    /** 每秒看一次谁走进了哪块地皮。 */
    void watch() {
        if (!enabled()) {
            return;
        }
        long now = System.currentTimeMillis();
        for (Player p : Bukkit.getOnlinePlayers()) {
            UUID id = p.getUniqueId();
            PlotHook.Info in = null;
            if (p.getWorld().getName().equalsIgnoreCase(world())) {
                try {
                    in = PlotHook.at(p.getLocation());
                } catch (RuntimeException | LinkageError ignored) {
                    // PlotSquared 还没加载好，下一秒再看
                }
            }
            String key = in == null ? null : in.key();
            if (key == null) {
                inPlot.remove(id);
                continue;
            }
            if (key.equals(inPlot.put(id, key))) {
                continue;
            }
            enteredAt.put(id, now);
            if (muted.contains(id) || in.owner() == null || PlotHook.insider(key, id)) {
                continue;
            }
            boolean rated = vote(key, id) != null;
            long gap = cfg().getLong(rated ? "prompt-again-minutes" : "prompt-gap-minutes", rated ? 60 : 3) * 60_000L;
            Long lastAt = prompted.get(id + key);
            if (lastAt != null && now - lastAt < gap) {
                continue;
            }
            prompted.put(id + key, now);
            prompt(p, in);
        }
        if (prompted.size() > 5000) {
            prompted.clear();
        }
    }

    private Vote vote(String key, UUID rater) {
        Map<UUID, Vote> m = votes.get(key);
        return m == null ? null : m.get(rater);
    }

    /** 打分条：一排 1~10，点一下就打。 */
    private void prompt(Player p, PlotHook.Info in) {
        Vote mine = vote(in.key(), p.getUniqueId());
        String nm = nameOf(in.owner());
        String alias = in.alias() == null || in.alias().isEmpty() ? "" : "「" + in.alias() + "」";
        p.sendMessage(Text.c("&8&m                                                  "));
        p.sendMessage(Text.c("&d[地皮评选] &f这里是 &e" + nm + " &f的地皮" + alias + " &7" + standing(in.key())));
        if (resting(in.key())) {
            p.sendMessage(Text.c("&6★ 前几周的冠军，正在休赛（不参加排名，照样可以打分）"));
        }
        Component bar = Text.c(mine == null ? "&f打几分？ " : "&f你打过 &6" + mine.score() + " &f分，可以改： ");
        for (int i = 1; i <= 10; i++) {
            String color = i <= 3 ? "&c" : i <= 6 ? "&e" : i <= 8 ? "&a" : "&b";
            bar = bar.append(Text.c(color + "&l[" + i + "]")
                    .hoverEvent(HoverEvent.showText(Text.c("&f点一下打 " + color + i + " &f分")))
                    .clickEvent(ClickEvent.runCommand("/pingxuan rate " + i + " " + in.key())));
            if (i < 10) {
                bar = bar.append(Text.c(" "));
            }
        }
        p.sendMessage(bar);
        if (mine == null) {
            p.sendMessage(Text.c("&7先逛一逛再打分 · 每块地皮打一次得 &6" + cfg().getLong("rater.per-plot", 200) + " &7金币 ")
                    .append(button("&8[不再提示]", "&f以后走进地皮不弹打分条，/px tips 再打开", "/pingxuan tips")));
        }
    }

    private String standing(String key) {
        Map<UUID, Vote> m = votes.get(key);
        if (m == null || m.isEmpty()) {
            return "本周还没人打分，你来开个头";
        }
        List<Entry> r = ranking();
        for (int i = 0; i < r.size(); i++) {
            if (r.get(i).key().equals(key)) {
                return "本周第 " + (i + 1) + " 名 · " + m.size() + " 人打分";
            }
        }
        return m.size() + " 人打分";
    }

    private static Component button(String text, String hover, String cmd) {
        return Text.c(text).hoverEvent(HoverEvent.showText(Text.c(hover))).clickEvent(ClickEvent.runCommand(cmd));
    }

    // ------------------------------------------------------------------ 指令

    /** /px [rate 分数 [地皮] | theme 地皮 | next | tips]，不带参数打开界面。 */
    void command(Player p, String[] a) {
        if (a.length == 0) {
            open(p);
            return;
        }
        if (!enabled()) {
            tell(p, "&c评选没有开启");
            return;
        }
        switch (a[0].toLowerCase(Locale.ROOT)) {
            case "rate", "dafen", "打分" -> {
                if (a.length < 2) {
                    PlotHook.Info in = here(p);
                    if (in == null) {
                        tell(p, "&c先走到别人的地皮里再打分");
                    } else if (PlotHook.insider(in.key(), p.getUniqueId())) {
                        tell(p, "&c这是你自己（或你参与）的地皮，不能打分");
                    } else {
                        prompt(p, in);
                    }
                    return;
                }
                rate(p, a[1], a.length > 2 ? a[2] : null);
            }
            case "theme" -> {
                if (a.length > 1) {
                    themeVote(p, a[1]);
                }
            }
            case "next", "下一块" -> next(p);
            case "tips" -> {
                boolean off = muted.add(p.getUniqueId());
                if (!off) {
                    muted.remove(p.getUniqueId());
                }
                dirty = true;
                tell(p, off ? "&f走进地皮不再弹打分条了，再输一次 &e/px tips &f打开" : "&a走进地皮会弹打分条");
            }
            default -> open(p);
        }
    }

    private PlotHook.Info here(Player p) {
        return p.getWorld().getName().equalsIgnoreCase(world()) ? PlotHook.at(p.getLocation()) : null;
    }

    private void rate(Player p, String num, String key) {
        int score;
        try {
            score = Integer.parseInt(num);
        } catch (NumberFormatException e) {
            score = 0;
        }
        if (score < 1 || score > 10) {
            tell(p, "&c分数填 1 到 10，比如 &e/px rate 8");
            return;
        }
        PlotHook.Info in = here(p);
        if (in == null || key != null && !key.equals(in.key())) {
            tell(p, "&c要站在那块地皮里才能打分");
            return;
        }
        UUID id = p.getUniqueId();
        if (PlotHook.insider(in.key(), id)) {
            tell(p, "&c这是你自己（或你参与）的地皮，不能打分");
            return;
        }
        int needMin = cfg().getInt("rater.min-play-minutes", 60);
        if (p.getStatistic(Statistic.PLAY_ONE_MINUTE) < needMin * 60 * 20) {
            tell(p, "&c在本服玩满 " + needMin + " 分钟才能打分");
            return;
        }
        long stay = cfg().getLong("rater.min-stay-seconds", 15);
        long been = in.key().equals(inPlot.get(id)) ? (System.currentTimeMillis() - enteredAt.getOrDefault(id, System.currentTimeMillis())) / 1000 : 0;
        Vote old = vote(in.key(), id);
        if (old == null && been < stay) {
            tell(p, "&e先逛一逛，再过 " + (stay - been) + " 秒就能打分");
            return;
        }
        votes.computeIfAbsent(in.key(), k -> new HashMap<>()).put(id, new Vote(score, old != null && old.theme()));
        dirty = true;
        cacheAt = 0;
        p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 0.8f + score * 0.08f);
        tell(p, "&f给 &e" + nameOf(in.owner()) + " &f的地皮打了 &6" + score + " &f分" + (old == null ? "" : "&7（原来 " + old.score() + " 分）"));
        if (old == null) {
            pay(p, in.key());
            notifyOwner(in.owner(), score);
        }
        Component tail = Text.c("");
        if (!theme().isEmpty() && !(old != null && old.theme())) {
            tail = tail.append(button("&d&l[切合主题「" + theme() + "」]", "&f觉得符合本周主题就点一下，票最多的拿主题奖",
                    "/pingxuan theme " + in.key())).append(Text.c("  "));
        }
        tail = tail.append(button("&a&l[▶ 去下一块]", "&f传送到一块你还没打过分的地皮", "/pingxuan next")).append(Text.c("  "))
                .append(button("&e&l[看排行]", "&f打开评选界面", "/pingxuan"));
        p.sendMessage(tail);
    }

    /** 打分的钱：每周每块一次，打满几块另给。 */
    private void pay(Player p, String key) {
        Set<String> done = paid.computeIfAbsent(p.getUniqueId(), k -> new HashSet<>());
        if (!done.add(key)) {
            return;
        }
        pl.daily.rated(p);
        int n = done.size();
        long each = cfg().getLong("rater.per-plot", 200);
        if (each > 0 && n <= cfg().getInt("rater.max-paid", 30)) {
            pl.deposit(p, each);
            p.sendMessage(Text.c("&7 · 打分奖励 &6+" + Text.num(each) + " &7金币，本周已打 " + n + " 块"));
        }
        long bonus = cfg().getLong("rater.milestones." + n, 0);
        if (bonus > 0) {
            pl.deposit(p, bonus);
            p.sendMessage(Text.c("&6★ 本周打满 " + n + " 块地皮，额外 &e+" + Text.num(bonus) + " &6金币"));
            p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.2f);
        }
    }

    private void themeVote(Player p, String key) {
        Vote v = vote(key, p.getUniqueId());
        if (v == null) {
            tell(p, "&c先给这块地皮打分");
            return;
        }
        if (v.theme()) {
            tell(p, "&7已经投过切题票了");
            return;
        }
        votes.get(key).put(p.getUniqueId(), new Vote(v.score(), true));
        dirty = true;
        cacheAt = 0;
        tell(p, "&d切题票 +1，主题「" + theme() + "」");
    }

    private void notifyOwner(UUID owner, int score) {
        Player o = Bukkit.getPlayer(owner);
        if (o != null) {
            o.sendMessage(Text.c("&d[地皮评选] &f有人给你的地皮打了 &6" + score + " &f分！&7（/px 看名次）"));
        } else {
            unread.merge(owner, 1, Integer::sum);
            dirty = true;
        }
    }

    /** 随机去一块没打过分的别人的地皮，打分少的优先。 */
    private void next(Player p) {
        UUID id = p.getUniqueId();
        List<PlotHook.Info> l = new ArrayList<>();
        for (PlotHook.Info i : PlotHook.visitable(world(), id)) {
            if (vote(i.key(), id) == null && !i.key().equals(inPlot.get(id))) {
                l.add(i);
            }
        }
        if (l.isEmpty()) {
            tell(p, "&a能逛的地皮这周都打过分了，下周日再来！");
            return;
        }
        Collections.shuffle(l);
        l.sort(Comparator.comparingInt(i -> votes.getOrDefault(i.key(), Map.of()).size()));
        go(p, l.get(0).key());
    }

    private void go(Player p, String key) {
        if (!PlotHook.canVisit(key, p.getUniqueId())) {
            tell(p, "&c这块地皮的主人关了参观");
            return;
        }
        Location to = PlotHook.home(key);
        if (to == null) {
            tell(p, "&c这块地皮已经不在了");
            return;
        }
        p.closeInventory();
        inPlot.remove(p.getUniqueId());   // 到了一定弹打分条
        prompted.remove(p.getUniqueId() + key);
        p.teleportAsync(to);
    }

    private static void tell(Player p, String s) {
        p.sendMessage(Text.c("&d[地皮评选] " + s));
    }

    // ------------------------------------------------------------------ 事件

    /** PlotSquared 自己的 /p rate 转到这里，免得分数打到两处。 */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onPlotRate(PlayerCommandPreprocessEvent e) {
        String[] a = e.getMessage().substring(1).trim().split("\\s+");
        if (a.length < 2 || !PLOT_COMMANDS.contains(a[0].toLowerCase(Locale.ROOT))
                || !(a[1].equalsIgnoreCase("rate") || a[1].equalsIgnoreCase("rt")) || !enabled()
                || !e.getPlayer().getWorld().getName().equalsIgnoreCase(world())) {
            return;
        }
        e.setCancelled(true);
        if (a.length > 2 && a[2].equalsIgnoreCase("next")) {
            next(e.getPlayer());
        } else {
            command(e.getPlayer(), a.length > 2 ? new String[]{"rate", a[2]} : new String[]{"rate"});
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Integer n = unread.remove(e.getPlayer().getUniqueId());
        if (n != null) {
            dirty = true;
            Bukkit.getScheduler().runTaskLater(pl, () -> tell(e.getPlayer(), "&f你不在的时候，有 &6" + n + " &f个人给你的地皮打了分 &7（/px 看名次）"), 60L);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        inPlot.remove(e.getPlayer().getUniqueId());
        enteredAt.remove(e.getPlayer().getUniqueId());
    }

    // ------------------------------------------------------------------ 排名与结算

    static String nameOf(UUID id) {
        if (id == null) {
            return "?";
        }
        OfflinePlayer op = Bukkit.getOfflinePlayer(id);
        return op.getName() == null ? "?" : op.getName();
    }

    private boolean resting(String key) {
        String until = pl.state.getString("build.rest." + key.replace('.', '_'));
        return until != null && latestSettle().toLocalDate().isBefore(LocalDate.parse(until));
    }

    /** 有分数的地皮（不看人数），key → Entry。 */
    private List<Entry> all() {
        double pull = cfg().getDouble("score.pull-count", 2);
        double base = cfg().getDouble("score.pull-to", 6);
        List<Entry> l = new ArrayList<>();
        for (var e : votes.entrySet()) {
            Map<UUID, Vote> m = e.getValue();
            if (m.isEmpty()) {
                continue;
            }
            PlotHook.Info in = PlotHook.byKey(e.getKey());
            if (in == null || in.owner() == null) {
                continue;
            }
            int n = 0;
            int sum = 0;
            int th = 0;
            for (var v : m.entrySet()) {
                if (PlotHook.insider(e.getKey(), v.getKey())) {
                    continue;   // 打完分才被拉进地皮的，不算
                }
                n++;
                sum += v.getValue().score();
                th += v.getValue().theme() ? 1 : 0;
            }
            if (n > 0) {
                l.add(new Entry(in.key(), in.id(), in.owner(), (sum + pull * base) / (n + pull), (double) sum / n, n, th));
            }
        }
        l.sort(Comparator.comparingDouble(Entry::score).reversed().thenComparing(Comparator.comparingInt(Entry::raters).reversed())
                .thenComparing(Entry::key));
        return l;
    }

    /** 上榜的：人数够、不在休赛、每个主人只留最好的一块。 */
    List<Entry> ranking() {
        if (!enabled()) {
            return List.of();
        }
        if (System.currentTimeMillis() - cacheAt < 30_000L) {
            return cache;
        }
        List<Entry> l = new ArrayList<>();
        Set<UUID> owners = new HashSet<>();
        try {
            for (Entry e : all()) {
                if (e.raters() >= minRaters() && !resting(e.key()) && owners.add(e.owner())) {
                    l.add(e);
                }
            }
        } catch (RuntimeException | LinkageError t) {
            pl.getLogger().warning("算地皮排名失败：" + t);
        }
        cache = l;
        cacheAt = System.currentTimeMillis();
        return l;
    }

    private Reward rankReward(int rank) {
        ConfigurationSection s = cfg().getConfigurationSection("rewards." + rank);
        return s == null ? null : new Reward(s);
    }

    String settle(boolean manual) {
        cacheAt = 0;
        List<Entry> r = ranking();
        List<Entry> everyone = all();
        String date = latestSettle().toLocalDate().toString();
        List<String> week = new ArrayList<>();
        QuestPlugin.broadcast(r.isEmpty()
                ? "&d[地皮评选] &f这周没有地皮被 " + minRaters() + " 人以上打分，轮空。去建筑世界逛逛，走进地皮就能打分！"
                : "&d&l[地皮评选] &f本周佳作出炉！");
        Set<UUID> rewarded = new HashSet<>();
        for (int i = 0; i < r.size(); i++) {
            Entry e = r.get(i);
            int rank = i + 1;
            Reward rw = rankReward(rank);
            if (rw == null) {
                break;
            }
            rw.giveOffline(pl, Bukkit.getOfflinePlayer(e.owner()));
            rewarded.add(e.owner());
            String line = "&f第 &6" + rank + " &f名：&e" + nameOf(e.owner()) + " &6" + one(e.score()) + " &f分（" + e.raters() + " 人打分）&7+"
                    + Text.num(rw.money) + " 金币";
            if (rank <= 3) {
                QuestPlugin.broadcast("&d[地皮评选] " + line);
            }
            Player o = Bukkit.getPlayer(e.owner());
            if (o != null && rank > 3) {
                tell(o, "&f你的地皮本周 " + line);
            }
            week.add(date + "|" + rank + "|" + nameOf(e.owner()) + "|" + one(e.score()) + "|" + e.raters() + "|" + e.key());
        }
        // 没进奖励名次，但有人认真打过分的，也有参与奖
        long join = cfg().getLong("participation", 0);
        if (join > 0) {
            for (Entry e : everyone) {
                if (e.raters() >= minRaters() && rewarded.add(e.owner())) {
                    pl.depositOffline(Bukkit.getOfflinePlayer(e.owner()), join);
                }
            }
        }
        // 主题奖
        String theme = theme();
        Entry best = null;
        for (Entry e : everyone) {
            if (e.themeVotes() >= cfg().getInt("theme-reward.min-votes", 2) && (best == null || e.themeVotes() > best.themeVotes())) {
                best = e;
            }
        }
        if (!theme.isEmpty() && best != null) {
            long m = cfg().getLong("theme-reward.money", 0);
            pl.depositOffline(Bukkit.getOfflinePlayer(best.owner()), m);
            QuestPlugin.broadcast("&d[地皮评选] &f主题「" + theme + "」奖：&e" + nameOf(best.owner()) + " &f" + best.themeVotes()
                    + " 票 &7+" + Text.num(m) + " 金币");
        }
        if (!r.isEmpty()) {
            champion(r.get(0));
        }
        List<String> hist = new ArrayList<>(week);
        hist.addAll(pl.state.getStringList("build.history"));
        pl.state.set("build.history", new ArrayList<>(hist.subList(0, Math.min(200, hist.size()))));
        pl.state.set("build.last-week", week);
        pl.state.set("build.last-settle", latestSettle().toInstant().toEpochMilli());
        pl.state.set("build.theme-index", pl.state.getLong("build.theme-index", 0) + 1);
        pl.saveState();
        int cleared = votes.size();
        votes.clear();
        paid.clear();
        prompted.clear();
        dirty = true;
        save();
        cacheAt = 0;
        if (!theme().isEmpty()) {
            QuestPlugin.broadcast("&d[地皮评选] &f新一周开始，本周主题：&d&l" + theme() + " &7（不按主题建也能参加排名）");
        }
        return "地皮评选结算" + (manual ? "（手动）" : "") + "：上榜 " + week.size() + "，清空 " + cleared + " 块地皮的评分";
    }

    /** 冠军：休赛几周、换称号、给「伯乐」发钱。 */
    private void champion(Entry e) {
        int rest = cfg().getInt("champion.rest-weeks", 2);
        if (rest > 0) {
            // 结算那天算起，休赛 rest 个完整的评选周
            pl.state.set("build.rest." + e.key().replace('.', '_'), latestSettle().toLocalDate().plusWeeks(rest).toString());
        }
        String title = cfg().getString("champion.title", "");
        String name = nameOf(e.owner());
        if (!title.isEmpty() && !name.equals("?") && Bukkit.getPluginManager().isPluginEnabled("SG-Title")) {
            String old = pl.state.getString("build.title-holder", "");
            if (!old.isEmpty() && !old.equals(name)) {
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "sgtitle take " + old + " " + title);
            }
            if (!old.equals(name)) {
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "sgtitle give " + name + " " + title);
            }
            pl.state.set("build.title-holder", name);
        }
        long money = cfg().getLong("champion.scout-money", 0);
        int need = cfg().getInt("champion.scout-score", 9);
        List<String> names = new ArrayList<>();
        for (var v : votes.getOrDefault(e.key(), Map.of()).entrySet()) {
            if (money > 0 && v.getValue().score() >= need && !PlotHook.insider(e.key(), v.getKey())) {
                pl.depositOffline(Bukkit.getOfflinePlayer(v.getKey()), money);
                names.add(nameOf(v.getKey()));
            }
        }
        if (!names.isEmpty()) {
            QuestPlugin.broadcast("&d[地皮评选] &f伯乐奖（给冠军打了 " + need + " 分以上）：&e" + String.join("、", names) + " &7每人 +" + Text.num(money) + " 金币");
        }
    }

    private static String one(double d) {
        return String.format("%.1f", d);
    }

    String preview() {
        cacheAt = 0;
        StringBuilder b = new StringBuilder("地皮评选（至少 " + minRaters() + " 人打分上榜），本周主题「" + theme() + "」：");
        int i = 1;
        for (Entry e : ranking()) {
            b.append("\n ").append(i++).append(". ").append(nameOf(e.owner())).append(" ").append(e.id()).append(" 综合 ")
                    .append(String.format("%.2f", e.score())).append(" 平均 ").append(String.format("%.2f", e.avg()))
                    .append(" / ").append(e.raters()).append(" 人 切题 ").append(e.themeVotes());
            if (i > 10) {
                break;
            }
        }
        return b.append("\n 有评分的地皮共 ").append(all().size()).append(" 块").toString();
    }

    /** 第 n 名「名字 综合分」 */
    String top(int n) {
        List<Entry> r = ranking();
        return n < 1 || n > r.size() ? "" : nameOf(r.get(n - 1).owner()) + " " + one(r.get(n - 1).score()) + " 分";
    }

    String last(int n) {
        List<String> w = pl.state.getStringList("build.last-week");
        if (n < 1 || n > w.size()) {
            return "";
        }
        String[] a = w.get(n - 1).split("\\|");
        return a[2] + " " + a[3] + " 分";
    }

    /** 本周一共有几个人打过分。 */
    int raterCount() {
        Set<UUID> s = new HashSet<>();
        votes.values().forEach(m -> s.addAll(m.keySet()));
        return s.size();
    }

    // ------------------------------------------------------------------ 界面

    private String money(String path) {
        return Text.num(cfg().getLong(path, 0));
    }

    ItemStack icon(Player p) {
        List<String> lore = new ArrayList<>();
        lore.add("&f逛别人的地皮，走进去就能打分");
        lore.add("&f冠军 &6" + money("rewards.1.money") + " &f金币，打分的人也有钱拿");
        if (!theme().isEmpty()) {
            lore.add("&f本周主题：&d" + theme());
        }
        lore.add("");
        lore.add("&f离结算还有 &e" + Text.dur(nextSettle() - System.currentTimeMillis()));
        lore.add("&e点击查看排行、开始逛");
        return Text.icon(Material.BRICKS, "&d&l每周地皮评选", lore, false);
    }

    void open(Player p) {
        QuestPlugin.Holder h = new QuestPlugin.Holder("contest", "");
        Inventory inv = Bukkit.createInventory(h, 54, Text.c("&8每周地皮评选"));
        h.inv = inv;
        for (int i = 0; i < 54; i++) {
            inv.setItem(i, Text.icon(Material.MAGENTA_STAINED_GLASS_PANE, "&r", List.of(), false));
        }
        inv.setItem(4, icon(p));
        List<Entry> r = ranking();
        int[] slots = {12, 13, 14, 19, 20, 21, 22, 23, 24, 25};
        Material[] medals = {Material.GOLD_BLOCK, Material.IRON_BLOCK, Material.COPPER_BLOCK};
        for (int i = 0; i < slots.length; i++) {
            Reward rw = rankReward(i + 1);
            String prize = rw == null ? "" : "&f奖励 &6" + Text.num(rw.money) + " &f金币";
            if (i < r.size()) {
                Entry e = r.get(i);
                inv.setItem(slots[i], Text.icon(i < 3 ? medals[i] : Material.BRICKS, "&e第 " + (i + 1) + " 名：&f" + nameOf(e.owner()), List.of(
                        "&f综合 &6" + one(e.score()) + " &f分 · 平均 " + one(e.avg()) + " · " + e.raters() + " 人打分",
                        "&f切题 &d" + e.themeVotes() + " &f票", prize, "", "&e点击去参观"), i == 0));
                h.slots.put(slots[i], "go:" + e.key());
            } else {
                inv.setItem(slots[i], Text.icon(Material.GLASS, "&7第 " + (i + 1) + " 名：虚位以待", List.of(prize), false));
            }
        }
        List<String> w = pl.state.getStringList("build.last-week");
        for (int i = 0; i < 3; i++) {
            int slot = 30 + i;
            if (i < w.size()) {
                String[] a = w.get(i).split("\\|");
                inv.setItem(slot, Text.icon(Material.PLAYER_HEAD, "&6上周第 " + a[1] + " 名：&f" + a[2], List.of(
                        "&6" + a[3] + " &f分 · " + a[4] + " 人打分", "&7" + a[0] + " 结算", "", "&e点击去参观"), false));
                if (a.length > 5 && a[5].contains(";")) {
                    h.slots.put(slot, "go:" + a[5]);
                }
            } else {
                inv.setItem(slot, Text.icon(Material.GLASS, "&7上周第 " + (i + 1) + " 名：无", List.of(), false));
            }
        }
        inv.setItem(38, Text.icon(Material.COMPASS, "&a&l▶ 开始逛", List.of(
                "&f随机传送到一块你还没打过分的地皮", "&f打完点聊天框里的「去下一块」接着逛"), true));
        h.slots.put(38, "next");
        int n = paid.getOrDefault(p.getUniqueId(), Set.of()).size();
        List<String> mine = new ArrayList<>(List.of("&f本周打了 &e" + n + " &f块地皮",
                "&f每块 &6" + money("rater.per-plot") + " &f金币，每周最多算 " + cfg().getInt("rater.max-paid", 30) + " 块"));
        ConfigurationSection ms = cfg().getConfigurationSection("rater.milestones");
        if (ms != null) {
            for (String k : ms.getKeys(false)) {
                mine.add((n >= Integer.parseInt(k) ? "&a✔ " : "&7○ ") + "打满 " + k + " 块：&6" + Text.num(ms.getLong(k)) + " &f金币");
            }
        }
        inv.setItem(39, Text.icon(Material.GOLD_INGOT, "&6&l我的打分奖励", mine, false));
        inv.setItem(40, Text.icon(Material.PAINTING, theme().isEmpty() ? "&7本周没有主题" : "&d&l本周主题：" + theme(), List.of(
                "&f打完分可以投「切题」票", "&f票最多的拿 &6" + money("theme-reward.money") + " &f金币，至少要 " + cfg().getInt("theme-reward.min-votes", 2) + " 票",
                "&7不按主题建，也照常参加排名"), false));
        inv.setItem(41, myPlot(p));
        inv.setItem(42, Text.icon(Material.NETHER_STAR, "&e&l规则", List.of(
                "&f1. 走进别人的地皮，聊天框会弹出 1~10 分，点一下", "&f2. 至少 " + minRaters() + " 人打分才上榜，随时能改分",
                "&f3. 综合分：打分的人越多越接近平均分", "&f4. 每人只算最好的一块；冠军地皮休赛 " + cfg().getInt("champion.rest-weeks", 2) + " 周",
                "&f5. 给冠军打 " + cfg().getInt("champion.scout-score", 9) + " 分以上的，得伯乐奖 &6" + money("champion.scout-money") + " &f金币",
                "&f6. 每周日 " + cfg().getString("settle-time", "20:00") + " 结算，分数清空",
                "&f7. 在本服玩满 " + cfg().getInt("rater.min-play-minutes", 60) + " 分钟、在那块地皮里待满 " + cfg().getLong("rater.min-stay-seconds", 15) + " 秒才能打分"), false));
        boolean off = muted.contains(p.getUniqueId());
        inv.setItem(43, Text.icon(off ? Material.GRAY_DYE : Material.LIME_DYE, "&f走进地皮弹打分条：" + (off ? "&7关" : "&a开"), List.of("&e点击切换"), false));
        h.slots.put(43, "tips");
        inv.setItem(45, Text.icon(Material.ARROW, "&f&l返回", List.of(), false));
        h.slots.put(45, "main");
        inv.setItem(53, Text.icon(Material.BARRIER, "&c&l关闭", List.of(), false));
        h.slots.put(53, "close");
        p.openInventory(inv);
    }

    private ItemStack myPlot(Player p) {
        List<Entry> l = enabled() ? all() : List.of();
        List<Entry> r = ranking();
        for (Entry e : l) {
            if (e.owner().equals(p.getUniqueId())) {
                int rank = r.indexOf(e) + 1;
                return Text.icon(Material.GRASS_BLOCK, "&a&l我的地皮", List.of(
                        "&f最好的一块 &7" + e.id(), "&f综合 &6" + one(e.score()) + " &f分 · " + e.raters() + " 人打分 · 切题 " + e.themeVotes() + " 票",
                        rank > 0 ? "&f现在第 &e" + rank + " &f名" : resting(e.key()) ? "&6冠军休赛中" : "&7还差 " + Math.max(0, minRaters() - e.raters()) + " 人打分才上榜"), false);
            }
        }
        return Text.icon(Material.GRASS_BLOCK, "&a&l我的地皮", List.of("&7本周还没人给你的地皮打分"), false);
    }

    void click(Player p, String act) {
        if (act.startsWith("go:")) {
            go(p, act.substring(3));
        } else if (act.equals("next")) {
            next(p);
        } else if (act.equals("tips")) {
            command(p, new String[]{"tips"});
            open(p);
        }
    }
}
