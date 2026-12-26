package pw.mc1800.sg.quest;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.Statistic;
import org.bukkit.block.data.Ageable;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityTameEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerShearEntityEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 每日委托、每周大单、全城委托（daily.yml）。
 * 每天换一批，每人抽到的不一样；进度从接到那一刻开始数。全城委托大家的进度加在一起。
 */
final class Daily implements Listener {

    static final String DAY = "daily";
    static final String WEEK = "weekly";
    static final String CITY = "city";

    /** 打怪、钓鱼、走到群系……这类事件。key 是生物/物品/群系/结构的名字。 */
    record Ev(String on, String key, String world, Material hand, double distance, int y, boolean night, boolean hostile) {
    }

    /** 一条委托的定义。 */
    static final class Task {
        String id;
        String name;
        Material icon;
        String level;
        String tag;
        List<String> desc;
        String needsWorld;
        String needsAdvancement;
        /** 统计类：以前至少做过这么多的人才会抽到（比如挖到过钻石，说明刷石机够档）。 */
        long needsDone;
        Reward reward;
        long goal;
        long scale;
        String unit;

        Statistic stat;
        final List<Material> materials = new ArrayList<>();
        final List<EntityType> entities = new ArrayList<>();
        boolean item;
        /** PAPI 数值（岛屿等级这类），进度 = 比接到时涨了多少。 */
        String papi = "";

        String on;
        List<String> keys = List.of();
        List<String> worlds = List.of();
        List<Material> hand = new ArrayList<>();
        double distance;
        boolean night;
        boolean hostile;
        boolean distinct;
        int minY;
        int maxY;

        boolean matches(Ev e) {
            if (on == null || !on.equals(e.on)) {
                return false;
            }
            if (!worlds.isEmpty() && !worlds.contains(e.world)) {
                return false;
            }
            if (!keys.isEmpty() && keys.stream().noneMatch(k -> on.equals("structure") ? Structures.same(k, e.key)
                    : k.equalsIgnoreCase(e.key) || ("minecraft:" + k).equalsIgnoreCase(e.key))) {
                return false;
            }
            return (hand.isEmpty() || hand.contains(e.hand)) && e.distance >= distance && (!night || e.night)
                    && (!hostile || e.hostile) && e.y >= minY && e.y <= maxY;
        }

        /** 统计类的当前总数。 */
        long total(Player p) {
            long sum = 0;
            if (!materials.isEmpty()) {
                for (Material m : materials) {
                    sum += p.getStatistic(stat, m);
                }
            } else if (!entities.isEmpty()) {
                for (EntityType t : entities) {
                    sum += p.getStatistic(stat, t);
                }
            } else {
                sum = p.getStatistic(stat);
            }
            return sum;
        }
    }

    /** 玩家手上的一条委托。 */
    static final class Entry {
        String id;
        /** 接到时的统计总数 */
        long base;
        /** 事件类的计数 */
        long count;
        final Set<String> seen = new HashSet<>();
        boolean done;
        boolean claimed;
    }

    /** 玩家的一块委托板（今天的 / 这周的 / 全城的）。 */
    static final class Board {
        long period = Long.MIN_VALUE;
        final List<Entry> entries = new ArrayList<>();
        int rerolls;
        boolean chest;
        /** 最近抽到过的：id → 哪一期 */
        final Map<String, Long> recent = new HashMap<>();
        int streak;
        long streakDay = Long.MIN_VALUE;

        Map<String, Object> save() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("period", period);
            m.put("rerolls", rerolls);
            m.put("chest", chest);
            m.put("streak", streak);
            m.put("streak-day", streakDay);
            List<String> rec = new ArrayList<>();
            recent.forEach((k, v) -> rec.add(k + "@" + v));
            m.put("recent", rec);
            List<Map<String, Object>> l = new ArrayList<>();
            for (Entry e : entries) {
                Map<String, Object> x = new LinkedHashMap<>();
                x.put("id", e.id);
                x.put("base", e.base);
                x.put("count", e.count);
                x.put("seen", new ArrayList<>(e.seen));
                x.put("done", e.done);
                x.put("claimed", e.claimed);
                l.add(x);
            }
            m.put("entries", l);
            return m;
        }

        static Board load(ConfigurationSection s) {
            Board b = new Board();
            b.period = s.getLong("period", Long.MIN_VALUE);
            b.rerolls = s.getInt("rerolls");
            b.chest = s.getBoolean("chest");
            b.streak = s.getInt("streak");
            b.streakDay = s.getLong("streak-day", Long.MIN_VALUE);
            for (String r : s.getStringList("recent")) {
                int i = r.lastIndexOf('@');
                if (i > 0) {
                    b.recent.put(r.substring(0, i), Long.parseLong(r.substring(i + 1)));
                }
            }
            for (Map<?, ?> m : s.getMapList("entries")) {
                Entry e = new Entry();
                e.id = String.valueOf(m.get("id"));
                e.base = m.get("base") instanceof Number n ? n.longValue() : 0;
                e.count = m.get("count") instanceof Number n ? n.longValue() : 0;
                if (m.get("seen") instanceof Collection<?> c) {
                    c.forEach(x -> e.seen.add(String.valueOf(x)));
                }
                e.done = Boolean.TRUE.equals(m.get("done"));
                e.claimed = Boolean.TRUE.equals(m.get("claimed"));
                b.entries.add(e);
            }
            return b;
        }
    }

    private record Prize(int weight, String name, Reward reward, boolean broadcast) {
    }

    private final QuestPlugin pl;
    private YamlConfiguration cfg = new YamlConfiguration();
    private final Map<String, Map<String, Task>> pools = new HashMap<>();
    private final Map<String, String> levelNames = new HashMap<>();
    private final Map<String, Reward> levelRewards = new HashMap<>();
    /** 开幸运箱时抽奖之外必得的一份（daily.chest-bonus），没写就是空的。 */
    private Reward chestBonus = new Reward(null);
    private final List<Prize> chest = new ArrayList<>();
    private boolean on;

    Daily(QuestPlugin pl) {
        this.pl = pl;
        reload();
    }

    // ------------------------------------------------------------------ 配置

    void reload() {
        File f = new File(pl.getDataFolder(), "daily.yml");
        on = f.exists();
        pools.clear();
        levelNames.clear();
        levelRewards.clear();
        chest.clear();
        if (!on) {
            return;
        }
        cfg = YamlConfiguration.loadConfiguration(f);
        ConfigurationSection lv = cfg.getConfigurationSection("levels");
        if (lv != null) {
            for (String k : lv.getKeys(false)) {
                levelNames.put(k, lv.getString(k + ".name", k));
                levelRewards.put(k, new Reward(lv.getConfigurationSection(k + ".reward")));
            }
        }
        pools.put(DAY, pool("pool"));
        pools.put(WEEK, pool("weekly-pool"));
        pools.put(CITY, pool("city.pool"));
        for (Map<?, ?> m : cfg.getMapList("daily.chest")) {
            YamlConfiguration y = new YamlConfiguration();
            m.forEach((k, v) -> y.set(String.valueOf(k), v));
            chest.add(new Prize(Math.max(1, y.getInt("weight", 1)), y.getString("name", "奖品"), new Reward(y), y.getBoolean("broadcast")));
        }
        chestBonus = new Reward(cfg.getConfigurationSection("daily.chest-bonus"));
        on = !pools.get(DAY).isEmpty();
        if (!on) {
            pl.getLogger().warning("daily.yml 没有可用的委托，每日委托关闭");
        }
    }

    boolean enabled() {
        return on;
    }

    boolean replaces(String chapter) {
        return on && cfg.getStringList("replaces").contains(chapter);
    }

    String summary() {
        return on ? "每日委托 " + pools.get(DAY).size() + " 种、每周 " + pools.get(WEEK).size() + " 种、全城 " + pools.get(CITY).size() + " 种" : "每日委托 关";
    }

    private Map<String, Task> pool(String path) {
        Map<String, Task> out = new LinkedHashMap<>();
        ConfigurationSection root = cfg.getConfigurationSection(path);
        if (root == null) {
            return out;
        }
        for (String id : root.getKeys(false)) {
            ConfigurationSection s = root.getConfigurationSection(id);
            Task t = s == null ? null : parse(id, s);
            if (t != null) {
                out.put(id, t);
            }
        }
        return out;
    }

    private Task parse(String id, ConfigurationSection s) {
        Task t = new Task();
        t.id = id;
        t.name = s.getString("name", id);
        t.icon = Text.mat(s.getString("icon"), Material.PAPER);
        t.level = s.getString("level", "");
        t.tag = s.getString("tag", "");
        t.desc = s.getStringList("desc");
        t.needsWorld = s.getString("needs-world", "").toLowerCase(Locale.ROOT);
        t.needsAdvancement = s.getString("needs-advancement", "");
        t.needsDone = s.getLong("needs-done", 0);
        t.papi = s.getString("placeholder", "");
        t.goal = Math.max(1, s.getLong("goal", 1));
        t.scale = Math.max(1, s.getLong("scale", 1));
        t.unit = s.getString("unit", "");
        t.reward = s.isConfigurationSection("reward") ? new Reward(s.getConfigurationSection("reward")) : levelRewards.get(t.level);
        if (t.reward == null) {
            t.reward = new Reward(null);
        }
        t.item = s.getBoolean("item");
        t.on = s.getString("event");
        t.keys = s.getStringList("keys");
        t.worlds = s.getStringList("worlds");
        t.distance = s.getDouble("distance", 0);
        t.night = s.getBoolean("night");
        t.hostile = s.getBoolean("hostile");
        t.distinct = s.getBoolean("distinct");
        t.minY = s.getInt("min-y", Integer.MIN_VALUE);
        t.maxY = s.getInt("max-y", Integer.MAX_VALUE);
        try {
            for (String m : s.getStringList("materials")) {
                t.materials.add(Material.valueOf(m));
            }
            for (String m : s.getStringList("hand")) {
                t.hand.add(Material.valueOf(m));
            }
            for (String e : s.getStringList("entities")) {
                t.entities.add(EntityType.valueOf(e));
            }
            if (s.contains("stat")) {
                t.stat = Statistic.valueOf(s.getString("stat"));
                boolean typed = t.stat.getType() != Statistic.Type.UNTYPED;
                if (typed == (t.materials.isEmpty() && t.entities.isEmpty())) {
                    throw new IllegalArgumentException("统计 " + t.stat + (typed ? " 要写 materials 或 entities" : " 不能带 materials / entities"));
                }
            }
            if ("structure".equals(t.on)) {
                for (String k : t.keys) {
                    if (!Structures.known(k)) {
                        throw new IllegalArgumentException("没有这种结构 " + k);
                    }
                }
            }
            if (t.needsDone > 0 && t.stat == null) {
                throw new IllegalArgumentException("needs-done 只能和 stat 一起用");
            }
            if (t.stat == null && !t.item && t.on == null && t.papi.isEmpty()) {
                throw new IllegalArgumentException("stat / item / event / placeholder 至少写一个");
            }
        } catch (IllegalArgumentException e) {
            pl.getLogger().warning("daily.yml 的 " + id + " 写错了，已跳过：" + e.getMessage());
            return null;
        }
        return t;
    }

    // ------------------------------------------------------------------ 期数

    private LocalDate today() {
        return LocalDateTime.now(ZoneId.of(cfg.getString("zone", "Asia/Shanghai"))).minusHours(cfg.getInt("reset-hour", 4)).toLocalDate();
    }

    private long period(String kind) {
        LocalDate d = today();
        return kind.equals(WEEK) ? d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).toEpochDay() : d.toEpochDay();
    }

    private long left(String kind) {
        ZoneId z = ZoneId.of(cfg.getString("zone", "Asia/Shanghai"));
        LocalDate next = LocalDate.ofEpochDay(period(kind)).plusDays(kind.equals(WEEK) ? 7 : 1);
        return next.atTime(cfg.getInt("reset-hour", 4), 0).atZone(z).toInstant().toEpochMilli() - System.currentTimeMillis();
    }

    // ------------------------------------------------------------------ 抽委托

    /** 拿到这一期的板子；换期了就结算旧的、重抽。 */
    private Board board(Player p, String kind) {
        PData d = pl.data(p);
        Board b = d.boards.computeIfAbsent(kind, k -> new Board());
        long now = period(kind);
        if (b.period != now) {
            boolean first = b.period == Long.MIN_VALUE;
            if (!first && !kind.equals(CITY)) {
                payLeftover(p, kind, b);
            }
            roll(p, kind, b, now);
            d.dirty = true;
            if (kind.equals(DAY)) {
                announce(p, b);
            }
        }
        return b;
    }

    /** 上一期做完了忘记领的，换期时自动发。 */
    private void payLeftover(Player p, String kind, Board b) {
        for (Entry e : b.entries) {
            Task t = task(kind, e);
            if (t != null && !t.item && !e.claimed && (e.done || progress(p, t, e) >= t.goal)) {
                e.claimed = true;
                t.reward.give(pl, p);
                if (kind.equals(DAY)) {
                    GuildHook.activity(p, "weituo", 1);
                }
                p.sendMessage(Text.c("&a上次的委托「&e" + t.name + "&a」做完没领，奖励补给你了。"));
            }
        }
    }

    private void roll(Player p, String kind, Board b, long now) {
        b.period = now;
        b.entries.clear();
        b.rerolls = 0;
        b.chest = false;
        long keep = kind.equals(WEEK) ? 7L * cfg.getInt("weekly.avoid-days", 1) : cfg.getInt("daily.avoid-days", 3);
        b.recent.values().removeIf(v -> now - v > keep);
        if (kind.equals(CITY)) {
            Task t = cityTask();
            if (t != null) {
                b.entries.add(entry(p, t));
            }
            return;
        }
        ConfigurationSection draw = cfg.getConfigurationSection(kind + ".draw");
        if (draw == null) {
            return;
        }
        for (String level : draw.getKeys(false)) {
            for (int i = 0; i < draw.getInt(level); i++) {
                Task t = pick(p, kind, b, level);
                if (t != null) {
                    b.entries.add(entry(p, t));
                    b.recent.put(t.id, now);
                }
            }
        }
    }

    private Entry entry(Player p, Task t) {
        Entry e = new Entry();
        e.id = t.id;
        e.base = t.stat != null ? t.total(p) : t.papi.isEmpty() ? 0 : high(p, t);
        return e;
    }

    /**
     * 这个数值到过的最高点。从最高点往上涨才算进度：先拆掉方块降等级、再放回去涨回来的不算。
     * 数值要等玩家重新计算（/is level）才会变，所以换期时读到的可能偏低，之后补算的部分会算进新一期。
     */
    private long high(Player p, Task t) {
        PData d = pl.data(p);
        long now = pl.papiNumber(p, t.papi);
        Long old = d.highs.get(t.papi);
        if (old == null || now > old) {
            d.highs.put(t.papi, now);
            d.dirty = true;
            return now;
        }
        return old;
    }

    /** 抽一个：先避开最近做过的和今天已有的类别，抽不出来再放宽。 */
    private Task pick(Player p, String kind, Board b, String level) {
        Set<String> tags = new HashSet<>();
        Set<String> have = new HashSet<>();
        for (Entry e : b.entries) {
            have.add(e.id);
            Task t = task(kind, e);
            if (t != null) {
                tags.add(t.tag);
            }
        }
        for (int loose = 0; loose < 3; loose++) {
            List<Task> l = new ArrayList<>();
            for (Task t : pools.get(kind).values()) {
                if (t.level.equals(level) && !have.contains(t.id) && allowed(p, t)
                        && (loose > 1 || !b.recent.containsKey(t.id)) && (loose > 0 || !tags.contains(t.tag))) {
                    l.add(t);
                }
            }
            if (!l.isEmpty()) {
                return l.get(ThreadLocalRandom.current().nextInt(l.size()));
            }
        }
        return null;
    }

    private boolean allowed(Player p, Task t) {
        if (!t.needsWorld.isEmpty() && !pl.data(p).worlds.contains(t.needsWorld)) {
            return false;
        }
        if (!t.needsAdvancement.isEmpty()) {
            var a = Cond.adv(t.needsAdvancement);
            return a != null && p.getAdvancementProgress(a).isDone();
        }
        if (t.needsDone > 0 && t.total(p) < t.needsDone) {
            return false;
        }
        return !"rate".equals(t.on) || pl.contest.enabled();
    }

    private Task task(String kind, Entry e) {
        return pools.getOrDefault(kind, Map.of()).get(e.id);
    }

    private void announce(Player p, Board b) {
        StringBuilder s = new StringBuilder();
        for (Entry e : b.entries) {
            Task t = task(DAY, e);
            if (t != null) {
                s.append(s.isEmpty() ? "" : "&7、").append("&e").append(t.name);
            }
        }
        Bukkit.getScheduler().runTaskLater(pl, () -> {
            if (p.isOnline()) {
                p.sendMessage(link("&2[每日委托] &f今天的委托贴出来了：" + s + " &a&l[点我看]", "打开每日委托"));
                Task c = cityTask();
                if (c != null && !cityDone()) {
                    p.sendMessage(link("&6[全城委托] &f今天全城一起：&e" + c.name + " &7" + cityText(c), "打开每日委托"));
                }
            }
        }, 60L);
    }

    private static Component link(String s, String hover) {
        return Text.c(s).clickEvent(ClickEvent.runCommand("/weituo")).hoverEvent(HoverEvent.showText(Text.c("&f" + hover)));
    }

    // ------------------------------------------------------------------ 进度

    private long progress(Player p, Task t, Entry e) {
        if (t.stat != null) {
            long now = t.total(p);
            if (now < e.base) {   // 统计被清过，从头数
                e.base = now;
            }
            return now - e.base;
        }
        if (!t.papi.isEmpty()) {
            return Math.max(0, high(p, t) - e.base);
        }
        if (t.item) {
            long n = 0;
            for (Material m : t.materials) {
                n += Cond.count(p, m);
            }
            return n;
        }
        return t.distinct ? e.seen.size() : e.count;
    }

    private void feed(Player p, Ev ev) {
        if (!on) {
            return;
        }
        for (String kind : new String[]{DAY, WEEK, CITY}) {
            Board b = board(p, kind);
            for (Entry e : b.entries) {
                Task t = task(kind, e);
                if (t == null || e.done || e.claimed || !t.matches(ev)) {
                    continue;
                }
                if (t.distinct) {
                    if (!e.seen.add(ev.on.equals("structure") ? Structures.family(ev.key) : ev.key)) {
                        continue;
                    }
                } else {
                    e.count++;
                }
                pl.data(p).dirty = true;
            }
        }
    }

    /** 每 2 秒：看进度到没到，更新全城委托。 */
    void scan(Player p, Location l, Set<String> structures, String biome) {
        if (!on) {
            return;
        }
        String w = l.getWorld().getName();
        feed(p, new Ev("biome", biome, w, null, 0, l.getBlockY(), false, false));
        feed(p, new Ev("height", "", w, null, 0, l.getBlockY(), false, false));
        for (String s : structures) {
            // 走进去一次算一次，站着不动不重复数：数种类的靠 seen，数次数的只有 goal 1
            feed(p, new Ev("structure", s, w, null, 0, l.getBlockY(), false, false));
        }
        for (String kind : new String[]{DAY, WEEK}) {
            for (Entry e : board(p, kind).entries) {
                Task t = task(kind, e);
                if (t == null || t.item || e.done || e.claimed || progress(p, t, e) < t.goal) {
                    continue;
                }
                e.done = true;
                pl.data(p).dirty = true;
                p.sendMessage(link("&a✔ " + (kind.equals(DAY) ? "每日委托" : "每周大单") + "「&e" + t.name + "&a」做完了！ &6&l[点我领奖]", "打开每日委托"));
                p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.4f);
            }
        }
        cityScan(p);
    }

    // ------------------------------------------------------------------ 全城委托

    /** 今天的全城委托：把池子洗一遍挨个来，一轮之内不重复。 */
    private Task cityTask() {
        List<Task> l = new ArrayList<>(pools.getOrDefault(CITY, Map.of()).values());
        if (l.isEmpty()) {
            return null;
        }
        long day = period(DAY);
        if (pl.state.getLong("city.day", Long.MIN_VALUE) == day) {
            Task t = pools.get(CITY).get(pl.state.getString("city.id", ""));
            if (t != null) {
                return t;
            }
        }
        long round = Math.floorDiv(day, l.size());
        Collections.shuffle(l, new Random(round * 7919L + 1222));
        Task t = l.get((int) Math.floorMod(day, (long) l.size()));
        pl.state.set("city", null);
        pl.state.set("city.day", day);
        pl.state.set("city.id", t.id);
        pl.saveState();
        return t;
    }

    private boolean cityDone() {
        return pl.state.getBoolean("city.done");
    }

    private Map<UUID, Long> cityParts() {
        Map<UUID, Long> m = new HashMap<>();
        ConfigurationSection s = pl.state.getConfigurationSection("city.parts");
        if (s != null) {
            for (String k : s.getKeys(false)) {
                m.put(UUID.fromString(k), s.getLong(k));
            }
        }
        return m;
    }

    private long citySum() {
        return cityParts().values().stream().mapToLong(Long::longValue).sum();
    }

    private String cityText(Task t) {
        long sum = Math.min(t.goal, citySum());
        return Text.num(sum / t.scale) + "/" + Text.num(t.goal / t.scale) + " " + t.unit;
    }

    private void cityScan(Player p) {
        Task t = cityTask();
        if (t == null || cityDone()) {
            return;
        }
        Board b = board(p, CITY);
        if (b.entries.isEmpty() || !b.entries.getFirst().id.equals(t.id)) {
            b.entries.clear();
            b.entries.add(entry(p, t));
        }
        long mine = progress(p, t, b.entries.getFirst());
        String path = "city.parts." + p.getUniqueId();
        if (mine <= pl.state.getLong(path)) {
            return;
        }
        pl.state.set(path, mine);
        long sum = citySum();
        if (sum >= t.goal) {
            citySettle(t);
        } else if (sum * 2 >= t.goal && !pl.state.getBoolean("city.half")) {
            pl.state.set("city.half", true);
            pl.saveState();
            Bukkit.broadcast(link("&6[全城委托] &e" + t.name + " &f已经过半：&e" + cityText(t) + "&f，再加把劲！", "打开每日委托"));
        }
    }

    private void citySettle(Task t) {
        Map<UUID, Long> parts = cityParts();
        pl.state.set("city.done", true);
        pl.saveState();
        List<UUID> l = new ArrayList<>(parts.keySet());
        l.sort((x, y) -> Long.compare(parts.get(y), parts.get(x)));
        Reward each = new Reward(cfg.getConfigurationSection("city.reward"));
        Reward top = new Reward(cfg.getConfigurationSection("city.top-reward"));
        long min = Math.max(1, t.goal * cfg.getInt("city.min-percent", 3) / 100);
        int n = 0;
        for (UUID id : l) {
            if (parts.get(id) < min) {
                continue;
            }
            each.giveOffline(pl, Bukkit.getOfflinePlayer(id));
            n++;
            Player on = Bukkit.getPlayer(id);
            if (on != null) {
                on.sendMessage(Text.c("&a全城委托奖励 &6+" + Text.num(each.money) + " &a金币"));
                on.playSound(on.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
            }
        }
        String best = "";
        if (!l.isEmpty()) {
            var op = Bukkit.getOfflinePlayer(l.getFirst());
            top.giveOffline(pl, op);
            best = "，出力最多的是 &e" + op.getName() + "&f，另得 &6" + Text.num(top.money) + " &f金币";
        }
        QuestPlugin.broadcast("&6[全城委托] &e" + t.name + " &f完成！" + n + " 人出力，每人 &6" + Text.num(each.money) + " &f金币" + best);
    }

    // ------------------------------------------------------------------ 事件

    private void feed(Player p, String on, String key) {
        feed(p, new Ev(on, key, p.getWorld().getName(), p.getInventory().getItemInMainHand().getType(), 0,
                p.getLocation().getBlockY(), !p.getWorld().isDayTime(), false));
    }

    void rated(Player p) {
        feed(p, "rate", "");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onKill(EntityDeathEvent e) {
        LivingEntity v = e.getEntity();
        Player p = v.getKiller();
        if (p == null || v instanceof Player) {
            return;
        }
        double dist = 0;
        Material hand = p.getInventory().getItemInMainHand().getType();
        if (v.getLastDamageCause() instanceof EntityDamageByEntityEvent d) {
            Entity by = d.getDamager();
            if (by instanceof Projectile) {
                hand = Material.BOW;
                dist = p.getWorld().equals(v.getWorld()) ? p.getLocation().distance(v.getLocation()) : 0;
            } else if (!by.equals(p)) {
                hand = Material.BEDROCK;   // 狼、TNT 之类打的，不算空手
            }
        }
        feed(p, new Ev("kill", v.getType().getKey().toString(), v.getWorld().getName(), hand, dist, v.getLocation().getBlockY(),
                !v.getWorld().isDayTime(), v instanceof Enemy));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHarvest(BlockBreakEvent e) {
        Material m = e.getBlock().getType();
        if (m == Material.MELON || m == Material.PUMPKIN) {
            return;   // 分不清是不是自己刚放的
        }
        if (e.getBlock().getBlockData() instanceof Ageable a && a.getMaximumAge() < 15 && a.getAge() == a.getMaximumAge()) {
            feed(e.getPlayer(), "harvest", m.getKey().toString());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFish(PlayerFishEvent e) {
        if (e.getState() == PlayerFishEvent.State.CAUGHT_FISH && e.getCaught() instanceof Item it) {
            feed(e.getPlayer(), "fish", it.getItemStack().getType().getKey().toString());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEat(PlayerItemConsumeEvent e) {
        if (e.getItem().getType().isEdible()) {
            feed(e.getPlayer(), "eat", e.getItem().getType().getKey().toString());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTame(EntityTameEvent e) {
        if (e.getOwner() instanceof Player p) {
            feed(p, "tame", e.getEntityType().getKey().toString());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onShear(PlayerShearEntityEvent e) {
        feed(e.getPlayer(), "shear", e.getEntity().getType().getKey().toString());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMilk(PlayerBucketFillEvent e) {
        if (e.getItemStack() != null && e.getItemStack().getType() == Material.MILK_BUCKET) {
            feed(e.getPlayer(), "milk", "minecraft:milk_bucket");
        }
    }

    // ------------------------------------------------------------------ 界面

    /** 还能领/还没做的数量，主界面用。 */
    int open(Player p, String kind) {
        return (int) board(p, kind).entries.stream().filter(e -> !e.claimed).count();
    }

    int claimed(Player p) {
        return (int) board(p, DAY).entries.stream().filter(e -> e.claimed).count();
    }

    int size(Player p) {
        return board(p, DAY).entries.size();
    }

    String cityName() {
        Task t = on ? cityTask() : null;
        return t == null ? "" : t.name;
    }

    String cityState() {
        Task t = on ? cityTask() : null;
        return t == null ? "" : cityDone() ? "已完成" : cityText(t);
    }

    /** 主任务界面上的三个图标。 */
    void mainIcons(Player p, Inventory inv, Map<Integer, String> slots) {
        Board b = board(p, DAY);
        List<String> lore = new ArrayList<>(List.of("&f每天凌晨 " + cfg.getInt("reset-hour", 4) + " 点换一批，每人抽到的不一样", ""));
        for (Entry e : b.entries) {
            Task t = task(DAY, e);
            if (t != null) {
                lore.add((e.claimed ? "&a✔ " : e.done ? "&6★ " : "&7· ") + "&f" + t.name);
            }
        }
        lore.add("");
        lore.add("&e▶ 点击打开");
        put(inv, slots, cfg.getInt("daily.slot", 30), Text.icon(Material.CLOCK, "&2&l每日委托", lore, b.entries.stream().anyMatch(e -> e.done && !e.claimed)), "daily");
        Task c = cityTask();
        if (c != null) {
            put(inv, slots, cfg.getInt("city.slot", 31), cityIcon(p, c), "daily");
        }
        if (!pools.get(WEEK).isEmpty()) {
            put(inv, slots, cfg.getInt("weekly.slot", 32), Text.icon(Material.CHEST_MINECART, "&3&l每周大单", List.of(
                    "&f每周一换一批，奖励更多", "", "&f还没做：&e" + open(p, WEEK) + "&7/" + board(p, WEEK).entries.size(), "", "&e▶ 点击打开"), false), "weekly");
        }
    }

    private static void put(Inventory inv, Map<Integer, String> slots, int slot, ItemStack it, String act) {
        inv.setItem(slot, it);
        slots.put(slot, act);
    }

    private ItemStack cityIcon(Player p, Task c) {
        List<String> lore = new ArrayList<>(c.desc);
        long sum = Math.min(c.goal, citySum());
        lore.add("");
        lore.add("&f全城进度：&e" + cityText(c));
        lore.add(QuestPlugin.bar((int) (sum * 100 / c.goal), 100));
        lore.add("&f我出的力：&e" + Text.num(pl.state.getLong("city.parts." + p.getUniqueId()) / c.scale) + " &f" + c.unit);
        lore.add("");
        long min = Math.max(1, c.goal * cfg.getInt("city.min-percent", 3) / 100);
        lore.add("&f完成后，出力满 &e" + Text.num(Math.max(1, min / c.scale)) + " &f" + c.unit + "的人每人 &6" + Text.num(cfg.getLong("city.reward.money")) + " 金币");
        lore.add("&f出力最多的另得 &6" + Text.num(cfg.getLong("city.top-reward.money")) + " 金币");
        lore.add(cityDone() ? "&a✔ 今天的已经完成，明天换新的" : "&7进度自动算，奖励自动发");
        return Text.icon(c.icon, "&6&l全城委托 · " + c.name, lore, cityDone());
    }

    private static final int[] SIX = {10, 11, 12, 14, 15, 16};
    private static final int[] FOUR = {10, 12, 14, 16};

    void show(Player p, String kind) {
        if (!on) {
            pl.openMain(p);
            return;
        }
        boolean day = kind.equals(DAY);
        Board b = board(p, kind);
        QuestPlugin.Holder h = new QuestPlugin.Holder(kind, "");
        Inventory inv = Bukkit.createInventory(h, 45, Text.c(day ? "&8每日委托" : "&8每周大单"));
        h.inv = inv;
        Material side = day ? Material.LIME_STAINED_GLASS_PANE : Material.CYAN_STAINED_GLASS_PANE;
        for (int i = 0; i < 45; i++) {
            if (i < 9 || i >= 36 || i % 9 == 0 || i % 9 == 8) {
                inv.setItem(i, Text.icon(side, "&r", List.of(), false));
            }
        }
        int limit = cfg.getInt(kind + ".reroll", 2);
        inv.setItem(4, Text.icon(day ? Material.CLOCK : Material.CHEST_MINECART, day ? "&2&l今天的委托" : "&3&l这周的大单", List.of(
                "&f进度从接到的时候开始数",
                "&f做完点一下领奖，忘了领下次自动补",
                "&f不想做的，&e右键&f换一个（还能换 &e" + Math.max(0, limit - b.rerolls) + " &f次）",
                "", "&f换新还要 &e" + Text.dur(left(kind))), false));
        int[] at = b.entries.size() <= 4 ? FOUR : SIX;
        for (int i = 0; i < b.entries.size() && i < at.length; i++) {
            Entry e = b.entries.get(i);
            Task t = task(kind, e);
            if (t != null) {
                inv.setItem(at[i], icon(p, t, e, b.rerolls < limit));
                h.slots.put(at[i], "d:" + e.id);
            }
        }
        if (day) {
            Task c = cityTask();
            if (c != null) {
                inv.setItem(29, cityIcon(p, c));
            }
            inv.setItem(31, chestIcon(b));
            h.slots.put(31, "chest");
            inv.setItem(33, streakIcon(b));
        }
        // 没有任务树的区（空岛的任务在 BentoBox 里）没有总览可回，直接回主菜单
        inv.setItem(36, Text.icon(Material.ARROW, pl.hasTaskMenu() ? "&f&l返回任务菜单" : pl.chapters.isEmpty() ? "&f&l返回主菜单" : "&f&l返回任务总览", List.of(), false));
        h.slots.put(36, pl.chapters.isEmpty() ? "menu" : "main");
        inv.setItem(40, day ? Text.icon(Material.CHEST_MINECART, "&3&l看每周大单", List.of(), false)
                : Text.icon(Material.CLOCK, "&2&l看每日委托", List.of(), false));
        h.slots.put(40, day ? "weekly" : "daily");
        inv.setItem(44, Text.icon(Material.BARRIER, "&c&l关闭", List.of(), false));
        h.slots.put(44, "close");
        p.openInventory(inv);
    }

    private ItemStack icon(Player p, Task t, Entry e, boolean canReroll) {
        List<Component> lore = new ArrayList<>();
        lore.add(Text.c(levelNames.getOrDefault(t.level, "")));
        for (String s : t.desc) {
            lore.add(Text.c(s));
        }
        lore.add(Text.c(""));
        long cur = Math.min(t.goal, progress(p, t, e));
        boolean ok = e.done || cur >= t.goal;
        if (!e.claimed) {
            if (ok) {
                cur = t.goal;
            }
            lore.add(Text.c("&f进度：" + (ok ? "&a" : "&e") + Text.num(cur / t.scale) + "&7/" + Text.num(t.goal / t.scale) + " " + t.unit
                    + " " + QuestPlugin.bar((int) (cur * 100 / t.goal), 100)));
            if (t.distinct && !e.seen.isEmpty() && !ok) {
                Component c = Text.c("&7已有：");
                int k = 0;
                for (String s : e.seen) {
                    if (k++ > 0) {
                        c = c.append(Text.c("&7、"));
                    }
                    c = c.append(name(t, s));
                }
                lore.add(c);
            }
        }
        lore.add(Text.c("&f奖励："));
        lore.addAll(t.reward.lines);
        lore.add(Text.c(""));
        if (e.claimed) {
            lore.add(Text.c("&a✔ 已完成"));
        } else if (ok) {
            lore.add(Text.c(t.item ? "&a&l点击交付并领奖！" : "&a&l点击领奖！"));
        } else {
            lore.add(Text.c(t.item ? "&7东西放背包里，够了点这里交（会收走）" : "&7做到了会在聊天框提醒你"));
            if (canReroll) {
                lore.add(Text.c("&e右键换一个"));
            }
        }
        return Text.iconC(t.icon, (e.claimed ? "&a✔ " : ok ? "&6★ " : "&e") + t.name, lore, ok || e.claimed);
    }

    /** 「不同种类」已经有哪些，用客户端自带的翻译显示中文。 */
    private static Component name(Task t, String key) {
        String k = key.startsWith("minecraft:") ? key.substring(10) : key;
        String tr = switch (t.on) {
            case "kill", "tame" -> "entity.minecraft." + k;
            case "biome" -> "biome.minecraft." + k;
            case "structure" -> null;
            default -> "item.minecraft." + k;
        };
        if (tr == null) {
            return Text.c("&f" + STRUCTURE_NAMES.getOrDefault(k, k));
        }
        return Component.translatable(tr, net.kyori.adventure.text.format.NamedTextColor.WHITE);
    }

    private static final Map<String, String> STRUCTURE_NAMES = Map.ofEntries(Map.entry("village", "村庄"), Map.entry("ruined_portal", "废弃传送门"),
            Map.entry("shipwreck", "沉船"), Map.entry("mineshaft", "废弃矿井"), Map.entry("ocean_ruin", "海底废墟"), Map.entry("igloo", "雪屋"),
            Map.entry("desert_pyramid", "沙漠神殿"), Map.entry("jungle_pyramid", "丛林神庙"), Map.entry("swamp_hut", "女巫小屋"),
            Map.entry("pillager_outpost", "掠夺者前哨站"), Map.entry("mansion", "林地府邸"), Map.entry("monument", "海底神殿"),
            Map.entry("stronghold", "要塞"), Map.entry("fortress", "下界要塞"), Map.entry("bastion_remnant", "堡垒遗迹"),
            Map.entry("end_city", "末地城"), Map.entry("ancient_city", "古代城市"), Map.entry("trial_chambers", "试炼密室"),
            Map.entry("trail_ruins", "古迹废墟"), Map.entry("buried_treasure", "埋藏的宝藏"), Map.entry("nether_fossil", "下界化石"), Map.entry("abandoned_camp", "废弃营地"));

    private ItemStack chestIcon(Board b) {
        long done = b.entries.stream().filter(e -> e.claimed).count();
        List<String> lore = new ArrayList<>(List.of("&f今天的委托全部做完就能开", "&f可能开出：", ""));
        for (Prize z : chest) {
            lore.add("&7 · " + z.name);
        }
        if (cfg.isConfigurationSection("daily.chest-bonus")) {
            lore.add("&f另外必得：");
            for (String t : cfg.getStringList("daily.chest-bonus.text")) {
                lore.add("&7 · " + t);
            }
        }
        lore.add("");
        if (b.chest) {
            lore.add("&a✔ 今天开过了");
        } else if (!b.entries.isEmpty() && done == b.entries.size()) {
            lore.add("&a&l点击打开！");
        } else {
            lore.add("&f还差 &e" + (b.entries.size() - done) + " &f个委托");
        }
        return Text.icon(b.chest ? Material.CHEST : Material.ENDER_CHEST, "&d&l幸运箱", lore, !b.chest && !b.entries.isEmpty() && done == b.entries.size());
    }

    private ItemStack streakIcon(Board b) {
        int need = cfg.getInt("daily.streak.need", 4);
        long day = period(DAY);
        int s = b.streakDay >= day - 1 ? b.streak : 0;
        List<String> lore = new ArrayList<>(List.of("&f一天做完 &e" + need + " &f个委托算一天", "&f断一天从头来", ""));
        ConfigurationSection rs = cfg.getConfigurationSection("daily.streak.rewards");
        int cycle = cycle(rs);
        int in = s == 0 ? 0 : (s - 1) % cycle + 1;
        if (rs != null) {
            for (String k : rs.getKeys(false)) {
                int d = Integer.parseInt(k);
                StringBuilder r = new StringBuilder("&6" + Text.num(rs.getLong(k + ".money")) + " 金币");
                for (String t : rs.getStringList(k + ".text")) {
                    r.append("&7、&f").append(t);
                }
                lore.add((in >= d ? "&a✔ " : "&7· ") + "&f第 " + d + " 天：" + r);
            }
        }
        lore.add("");
        lore.add("&f现在连续 &e" + s + " &f天" + (b.streakDay == day ? "&a（今天算上了）" : ""));
        return Text.icon(Material.CAMPFIRE, "&6&l连续天数", lore, b.streakDay == day);
    }

    private static int cycle(ConfigurationSection rs) {
        int c = 1;
        if (rs != null) {
            for (String k : rs.getKeys(false)) {
                c = Math.max(c, Integer.parseInt(k));
            }
        }
        return c;
    }

    // ------------------------------------------------------------------ 点击

    void click(Player p, String kind, String act, boolean right) {
        if (act.equals("chest")) {
            openChest(p);
        } else if (act.startsWith("d:")) {
            Board b = board(p, kind);
            for (int i = 0; i < b.entries.size(); i++) {
                Entry e = b.entries.get(i);
                Task t = task(kind, e);
                if (t != null && e.id.equals(act.substring(2)) && !e.claimed) {
                    boolean ok = e.done || progress(p, t, e) >= t.goal;
                    if (ok) {
                        claim(p, kind, b, t, e);
                    } else if (right) {
                        reroll(p, kind, b, i, t);
                    } else {
                        bad(p, t.item ? "&e东西还不够：需要 " + t.goal + " " + t.unit : "&e还没做到，加油！不想做可以右键换一个");
                        return;
                    }
                    break;
                }
            }
        } else {
            return;
        }
        show(p, kind);
    }

    private static void bad(Player p, String s) {
        p.sendMessage(Text.c(s));
        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 1f, 0.8f);
    }

    /** 做完了、不用交物品、还没领的委托。 */
    private boolean ready(Player p, String kind, Entry e) {
        Task t = task(kind, e);
        return t != null && !t.item && !e.claimed && (e.done || progress(p, t, e) >= t.goal);
    }

    int claimable(Player p) {
        int n = 0;
        for (String kind : new String[]{DAY, WEEK}) {
            n += (int) board(p, kind).entries.stream().filter(e -> ready(p, kind, e)).count();
        }
        return n;
    }

    /** 一键领取里委托的部分；背包满了就停。返回领了几个。 */
    int claimAll(Player p) {
        int n = 0;
        for (String kind : new String[]{DAY, WEEK}) {
            Board b = board(p, kind);
            for (Entry e : List.copyOf(b.entries)) {
                if (!QuestPlugin.bagFull(p) && ready(p, kind, e)) {
                    claim(p, kind, b, task(kind, e), e);
                    n++;
                }
            }
        }
        return n;
    }

    private void claim(Player p, String kind, Board b, Task t, Entry e) {
        if (t.item) {
            long left = t.goal;
            for (Material m : t.materials) {
                int take = (int) Math.min(left, Cond.count(p, m));
                if (take > 0) {
                    Cond.takeItems(p, m, take);
                    left -= take;
                }
            }
        }
        e.done = true;
        e.claimed = true;
        pl.data(p).dirty = true;
        t.reward.give(pl, p);
        p.sendMessage(Text.c("&a✔ 完成委托「&e" + t.name + "&a」！"));
        p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.2f);
        if (kind.equals(DAY)) {
            GuildHook.activity(p, "weituo", 1);
            streak(p, b);
        }
        pl.data(p).save(pl.dataDir);
    }

    private void streak(Player p, Board b) {
        long day = b.period;
        long done = b.entries.stream().filter(x -> x.claimed).count();
        if (b.streakDay == day || done < cfg.getInt("daily.streak.need", 4)) {
            return;
        }
        b.streak = b.streakDay == day - 1 ? b.streak + 1 : 1;
        b.streakDay = day;
        ConfigurationSection rs = cfg.getConfigurationSection("daily.streak.rewards");
        int in = (b.streak - 1) % cycle(rs) + 1;
        p.sendMessage(Text.c("&6连续完成委托第 &e" + b.streak + " &6天！"));
        if (rs != null && rs.isConfigurationSection(String.valueOf(in))) {
            Reward r = new Reward(rs.getConfigurationSection(String.valueOf(in)));
            r.give(pl, p);
            p.sendMessage(Text.c("&6拿到连续 " + in + " 天的奖励：&e" + Text.num(r.money) + " 金币"
                    + (r.commands.isEmpty() ? "" : " 和技能经验券")));
        }
    }

    private void reroll(Player p, String kind, Board b, int i, Task old) {
        if (b.rerolls >= cfg.getInt(kind + ".reroll", 2)) {
            bad(p, "&e换的次数用完了");
            return;
        }
        Entry was = b.entries.remove(i);
        Task t = pick(p, kind, b, old.level);
        if (t == null || t.id.equals(old.id)) {
            b.entries.add(i, was);
            bad(p, "&e没有别的可换了");
            return;
        }
        b.entries.add(i, entry(p, t));
        b.recent.put(t.id, b.period);
        b.rerolls++;
        pl.data(p).dirty = true;
        p.sendMessage(Text.c("&f「" + old.name + "」换成了「&e" + t.name + "&f」"));
        p.playSound(p.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 1f, 1f);
    }

    private void openChest(Player p) {
        Board b = board(p, DAY);
        if (b.chest || b.entries.isEmpty() || b.entries.stream().anyMatch(e -> !e.claimed) || chest.isEmpty()) {
            bad(p, b.chest ? "&7今天开过了，明天再来" : "&e先把今天的委托都做完");
            return;
        }
        b.chest = true;
        pl.data(p).dirty = true;
        int sum = chest.stream().mapToInt(Prize::weight).sum();
        int r = ThreadLocalRandom.current().nextInt(sum);
        Prize got = chest.getLast();
        for (Prize z : chest) {
            r -= z.weight;
            if (r < 0) {
                got = z;
                break;
            }
        }
        got.reward.give(pl, p);
        chestBonus.give(pl, p);
        pl.data(p).save(pl.dataDir);
        p.sendMessage(Text.c("&d幸运箱开出了 " + got.name + "&d！"));
        p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
        if (got.broadcast) {
            QuestPlugin.broadcast("&d[幸运箱] &e" + p.getName() + " &f做完今天全部委托，开出了 " + got.name + "&f！");
        }
    }

    // ------------------------------------------------------------------ 管理

    String info(Player p) {
        StringBuilder s = new StringBuilder(summary() + "\n全城委托 " + cityName() + " " + cityState());
        if (p != null) {
            for (String kind : new String[]{DAY, WEEK}) {
                for (Entry e : board(p, kind).entries) {
                    Task t = task(kind, e);
                    s.append("\n").append(kind).append(" ").append(e.id).append(" ").append(t == null ? "?" : t.name + " " + progress(p, t, e) + "/" + t.goal)
                            .append(e.claimed ? " 已领" : e.done ? " 做完未领" : "");
                }
            }
        }
        return s.toString();
    }

    /** 管理/测试：重抽；指定 id 就把第一条换成它。 */
    String force(Player p, String kind, String id) {
        Board b = board(p, kind);
        if (id == null) {
            roll(p, kind, b, period(kind));
        } else {
            Task t = pools.getOrDefault(kind, Map.of()).get(id);
            if (t == null) {
                return "没有这个委托 " + id;
            }
            b.entries.removeIf(e -> e.id.equals(id));
            if (!b.entries.isEmpty() && b.entries.size() >= cfg.getConfigurationSection(kind + ".draw").getKeys(false).stream()
                    .mapToInt(k -> cfg.getInt(kind + ".draw." + k)).sum()) {
                b.entries.removeFirst();
            }
            b.entries.addFirst(entry(p, t));
        }
        pl.data(p).dirty = true;
        return info(p);
    }
}
