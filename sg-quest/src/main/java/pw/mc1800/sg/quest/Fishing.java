package pw.mc1800.sg.quest;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * 每日钓鱼大赛：默认每天 20:00~22:00，结束时前三名发奖。
 * mode: size 比谁在当天指定的水域里钓到的一条最大（长度由 SG-Yu 报过来，分数存成毫米）；没写或没装 SG-Yu 就按钓到的东西计分。
 */
final class Fishing implements Listener {

    private final QuestPlugin pl;
    private boolean running;
    private long endAt;
    private long startAt;
    private long forcedUntil;
    private String warnedDate = "";
    private final Map<UUID, Integer> scores = new HashMap<>();
    private final Map<UUID, String> names = new HashMap<>();
    /** 只有比大小时用：每人最大那条叫什么、一共钓了几条算数的。 */
    private final Map<UUID, String> bestFish = new HashMap<>();
    private final Map<UUID, Integer> caught = new HashMap<>();
    private final Map<UUID, BossBar> bars = new HashMap<>();
    private final Map<UUID, Location> spot = new HashMap<>();
    private final Map<UUID, Long> spotSince = new HashMap<>();
    private final Map<UUID, Boolean> afkWarned = new HashMap<>();

    Fishing(QuestPlugin pl) {
        this.pl = pl;
        // 重启前正在进行的比赛：分数接着算
        if (pl.state.getBoolean("fishing.running", false)) {
            ConfigurationSection s = pl.state.getConfigurationSection("fishing.scores");
            if (s != null) {
                for (String k : s.getKeys(false)) {
                    UUID id = UUID.fromString(k);
                    scores.put(id, s.getInt(k + ".score"));
                    names.put(id, s.getString(k + ".name", "?"));
                    bestFish.put(id, s.getString(k + ".fish", ""));
                    caught.put(id, s.getInt(k + ".caught"));
                }
            }
            running = true;
            endAt = pl.state.getLong("fishing.end", 0);
            startAt = endAt - 7_200_000L;
        }
    }

    private ConfigurationSection cfg() {
        ConfigurationSection s = pl.getConfig().getConfigurationSection("fishing");
        return s == null ? new org.bukkit.configuration.MemoryConfiguration() : s;
    }

    boolean enabled() {
        return cfg().getBoolean("enabled", true);
    }

    /** 比最大的一条。 */
    private boolean size() {
        return cfg().getString("mode", "points").equals("size") && Bukkit.getPluginManager().isPluginEnabled("SG-Yu");
    }

    /** 今天比哪种水域（编号）。按日期轮流，比赛开着时不会变。 */
    String zone() {
        ConfigurationSection z = cfg().getConfigurationSection("zones");
        if (!size() || z == null || z.getKeys(false).isEmpty()) {
            return "";
        }
        List<String> ids = List.copyOf(z.getKeys(false));
        return ids.get((int) Math.floorMod(now().toLocalDate().toEpochDay(), (long) ids.size()));
    }

    private String zoneName() {
        return cfg().getString("zones." + zone(), "");
    }

    private String show(int score) {
        return size() ? score / 10 + "." + score % 10 + " 厘米" : score + " 分";
    }

    private String fish(UUID id) {
        return size() ? bestFish.getOrDefault(id, "") + " " : "";
    }

    void reload() {
        // 配置每秒读取，不用缓存
    }

    private ZonedDateTime now() {
        return ZonedDateTime.now(ZoneId.of(cfg().getString("zone", "Asia/Shanghai")));
    }

    private LocalTime t(String key, String def) {
        return LocalTime.parse(cfg().getString(key, def));
    }

    /** 今天这场的开始/结束时间（毫秒）。 */
    private long todayAt(LocalTime lt) {
        ZonedDateTime n = now();
        return n.toLocalDate().atTime(lt).atZone(n.getZone()).toInstant().toEpochMilli();
    }

    long nextStart() {
        long s = todayAt(t("start", "20:00"));
        return System.currentTimeMillis() < s ? s : s + 86_400_000L;
    }

    boolean running() {
        return running;
    }

    void tick() {
        long now = System.currentTimeMillis();
        if (running) {
            if (now >= endAt) {
                finish();
            } else {
                updateBars();
                report(now);
            }
            return;
        }
        if (!enabled() || now < forcedUntil) {
            return;
        }
        long start = todayAt(t("start", "20:00"));
        long end = todayAt(t("end", "22:00"));
        String today = LocalDate.now(ZoneId.of(cfg().getString("zone", "Asia/Shanghai"))).toString();
        long warn = cfg().getLong("warn-minutes", 10) * 60_000L;
        if (now >= start - warn && now < start && !today.equals(warnedDate)) {
            warnedDate = today;
            QuestPlugin.broadcast("&b[钓鱼大赛] &f今晚 &e" + cfg().getString("start", "20:00") + " &f开赛，"
                    + Text.dur(start - now) + (size() ? "后开始！今晚比&b" + zoneName() + "&f里谁的一条最大，先找好地方，输入 &e/yutu &f看是哪种水。"
                    : "后开始！带上钓竿，在哪儿钓都算分。"));
        }
        if (now >= start && now < end && !today.equals(pl.state.getString("fishing.last-date", ""))) {
            begin(end, today);
        }
    }

    private void begin(long end, String date) {
        running = true;
        endAt = end;
        startAt = System.currentTimeMillis();
        nextReport = startAt + cfg().getLong("progress-minutes", 30) * 60_000L;
        scores.clear();
        names.clear();
        bestFish.clear();
        caught.clear();
        spot.clear();
        spotSince.clear();
        afkWarned.clear();
        pl.state.set("fishing.running", true);
        pl.state.set("fishing.end", end);
        pl.state.set("fishing.last-date", date);
        pl.state.set("fishing.scores", null);
        pl.saveState();
        // 周日同一时间有地皮评选结算，开赛公告晚一点发，免得互相盖住
        long delay = now().getDayOfWeek() == java.time.DayOfWeek.SUNDAY ? cfg().getLong("sunday-delay-seconds", 0) : 0;
        Bukkit.getScheduler().runTaskLater(pl, () -> {
            if (!running) {
                return;
            }
            QuestPlugin.broadcast("&b[钓鱼大赛] &f开赛啦！" + Text.dur(endAt - System.currentTimeMillis())
                    + "&f后结束。" + (size() ? "今晚比&b" + zoneName() + "&f里谁的一条最大，在别的水里钓的不算。" : "鳕鱼 1 分、鲑鱼 2 分、热带鱼/河豚 5 分、宝藏 10 分。")
                    + "输入 &e/dy &f看排名。");
            for (Player p : Bukkit.getOnlinePlayers()) {
                p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 1f, 1.2f);
            }
        }, delay * 20);
        updateBars();
    }

    void forceStart(int minutes) {
        if (running) {
            finish();
        }
        forcedUntil = System.currentTimeMillis() + minutes * 60_000L;
        begin(forcedUntil, pl.state.getString("fishing.last-date", ""));
    }

    void forceStop() {
        if (running) {
            finish();
        }
        forcedUntil = 0;
    }

    /** 比赛中每隔 progress-minutes 分钟公屏播报一次前三名和剩余时间（0 = 不播报）。 */
    private long nextReport;

    private void report(long now) {
        long every = cfg().getLong("progress-minutes", 30) * 60_000L;
        if (every <= 0) {
            return;
        }
        if (nextReport == 0) {
            nextReport = now + every;
            return;
        }
        if (now < nextReport || endAt - now < 60_000L) {
            return;
        }
        nextReport = now + every;
        List<Map.Entry<UUID, Integer>> r = ranking();
        StringBuilder b = new StringBuilder("&b[钓鱼大赛] &f进行中，还剩 &e" + Text.dur(endAt - now) + "&f。");
        if (r.isEmpty()) {
            b.append("&7还没人钓到鱼，快来抢第一！");
        } else {
            b.append("当前：");
            for (int i = 0; i < Math.min(3, r.size()); i++) {
                Map.Entry<UUID, Integer> e = r.get(i);
                String nm = names.getOrDefault(e.getKey(), Bukkit.getOfflinePlayer(e.getKey()).getName());
                b.append(i == 0 ? "" : "&7、").append("&6第").append(i + 1).append(" &e").append(nm).append(" &f").append(fish(e.getKey())).append(show(e.getValue()));
            }
        }
        b.append(" &7输入 &e/dy &7看排名");
        QuestPlugin.broadcast(b.toString());
    }

    private List<Map.Entry<UUID, Integer>> ranking() {
        List<Map.Entry<UUID, Integer>> l = new ArrayList<>(scores.entrySet());
        l.sort((a, b) -> b.getValue() - a.getValue());
        return l;
    }

    private void finish() {
        running = false;
        hideBars();
        List<Map.Entry<UUID, Integer>> r = ranking();
        int minJoin = cfg().getInt("participation-min-score", 20);
        QuestPlugin.broadcast("&b[钓鱼大赛] &f比赛结束！");
        List<String> last = new ArrayList<>();
        for (int i = 0; i < r.size(); i++) {
            Map.Entry<UUID, Integer> e = r.get(i);
            OfflinePlayer op = Bukkit.getOfflinePlayer(e.getKey());
            String nm = names.getOrDefault(e.getKey(), op.getName());
            if (i < 3 && e.getValue() > 0) {
                new Reward(cfg().getConfigurationSection("rewards." + (i + 1))).giveOffline(pl, op);
                QuestPlugin.broadcast("&b[钓鱼大赛] &f第 &6" + (i + 1) + " &f名：&e" + nm + " &f" + fish(e.getKey()) + show(e.getValue()));
                last.add(nm + " " + fish(e.getKey()) + show(e.getValue()));
            } else if (size() ? caught.getOrDefault(e.getKey(), 0) >= cfg().getInt("participation-min-fish", 10) : e.getValue() >= minJoin) {
                new Reward(cfg().getConfigurationSection("rewards.join")).giveOffline(pl, op);
                Player p = op.getPlayer();
                if (p != null) {
                    p.sendMessage(Text.c("&b[钓鱼大赛] &f你" + (size() ? "最大的一条是 " + fish(e.getKey()) : "得了 ") + show(e.getValue()) + "，拿到参与奖。"));
                }
            }
        }
        if (r.isEmpty()) {
            QuestPlugin.broadcast("&b[钓鱼大赛] &7今天没人钓到鱼……");
        }
        pl.state.set("fishing.running", false);
        pl.state.set("fishing.scores", null);
        pl.state.set("fishing.last-top", last);
        pl.saveState();
        scores.clear();
        names.clear();
    }

    void shutdown() {
        hideBars();
        if (running) {
            saveScores();
        }
    }

    private void saveScores() {
        pl.state.set("fishing.scores", null);
        for (Map.Entry<UUID, Integer> e : scores.entrySet()) {
            pl.state.set("fishing.scores." + e.getKey() + ".score", e.getValue());
            pl.state.set("fishing.scores." + e.getKey() + ".name", names.get(e.getKey()));
            pl.state.set("fishing.scores." + e.getKey() + ".fish", bestFish.get(e.getKey()));
            pl.state.set("fishing.scores." + e.getKey() + ".caught", caught.get(e.getKey()));
        }
        pl.saveState();
    }

    void quit(Player p) {
        BossBar b = bars.remove(p.getUniqueId());
        if (b != null) {
            p.hideBossBar(b);
        }
    }

    private void updateBars() {
        long left = endAt - System.currentTimeMillis();
        float prog = Math.max(0f, Math.min(1f, left / (float) Math.max(1, endAt - startAt)));
        for (Player p : Bukkit.getOnlinePlayers()) {
            int sc = scores.getOrDefault(p.getUniqueId(), 0);
            Component title = Text.c("&b钓鱼大赛 &f剩 &e" + Text.dur(left) + (size() ? " &7| &f今晚比&b" + zoneName() + " &7| &f我最大 &a" + show(sc) : " &7| &f我的分数 &a" + sc) + " &7| &f第 &e" + rankOf(p.getUniqueId()) + " &f名");
            BossBar b = bars.get(p.getUniqueId());
            if (b == null) {
                b = BossBar.bossBar(title, prog, BossBar.Color.BLUE, BossBar.Overlay.PROGRESS);
                bars.put(p.getUniqueId(), b);
                p.showBossBar(b);
            } else {
                b.name(title);
                b.progress(prog);
            }
        }
    }

    private void hideBars() {
        for (Map.Entry<UUID, BossBar> e : bars.entrySet()) {
            Player p = Bukkit.getPlayer(e.getKey());
            if (p != null) {
                p.hideBossBar(e.getValue());
            }
        }
        bars.clear();
    }

    String rankOf(UUID id) {
        if (!scores.containsKey(id)) {
            return "-";
        }
        List<Map.Entry<UUID, Integer>> r = ranking();
        for (int i = 0; i < r.size(); i++) {
            if (r.get(i).getKey().equals(id)) {
                return String.valueOf(i + 1);
            }
        }
        return "-";
    }

    /** 第 n 名「名字 分数」，没有返回空串。 */
    String top(int n) {
        List<Map.Entry<UUID, Integer>> r = ranking();
        if (n < 1 || n > r.size()) {
            return "";
        }
        Map.Entry<UUID, Integer> e = r.get(n - 1);
        return names.getOrDefault(e.getKey(), "?") + " " + fish(e.getKey()) + show(e.getValue());
    }

    String lastTop(int n) {
        List<String> l = pl.state.getStringList("fishing.last-top");
        return n >= 1 && n <= l.size() ? l.get(n - 1) : "";
    }

    String stateText() {
        if (running) {
            return "进行中，还剩 " + Text.dur(endAt - System.currentTimeMillis());
        }
        return enabled() ? Text.dur(nextStart() - System.currentTimeMillis()) + "后开赛" : "暂停";
    }

    int score(UUID id) {
        return scores.getOrDefault(id, 0);
    }

    private int points(ItemStack it) {
        ConfigurationSection pts = cfg().getConfigurationSection("points");
        String k = it.getType().name();
        if (pts != null && pts.contains(k)) {
            return pts.getInt(k);
        }
        boolean treasure = cfg().getStringList("treasure").contains(k);
        if ((it.getType() == Material.BOW || it.getType() == Material.FISHING_ROD) && !it.getEnchantments().isEmpty()) {
            treasure = true;
        }
        return treasure ? cfg().getInt("treasure-points", 10) : 0;
    }

    /** 奖杯钓竿是纪念品，不能用来钓鱼。 */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onTrophyUse(PlayerFishEvent e) {
        if (e.getState() != PlayerFishEvent.State.FISHING) {
            return;
        }
        ItemStack rod = e.getPlayer().getInventory().getItemInMainHand();
        if (rod.getType() != Material.FISHING_ROD) {
            rod = e.getPlayer().getInventory().getItemInOffHand();
        }
        if (rod.hasItemMeta() && rod.getItemMeta().getPersistentDataContainer().has(Reward.TROPHY)) {
            e.setCancelled(true);
            e.getPlayer().sendActionBar(Text.c("&6这是钓鱼大赛的奖杯，收藏用的，不能拿来钓鱼"));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFish(PlayerFishEvent e) {
        if (!running || size() || e.getState() != PlayerFishEvent.State.CAUGHT_FISH || !(e.getCaught() instanceof Item item)) {
            return;
        }
        Player p = e.getPlayer();
        UUID id = p.getUniqueId();
        if (tooLong(p)) {
            return;
        }
        int pt = points(item.getItemStack());
        if (pt <= 0) {
            return;
        }
        int total = scores.merge(id, pt, Integer::sum);
        names.put(id, p.getName());
        p.sendActionBar(Text.c("&b钓鱼大赛 &a+" + pt + " 分 &7| &f共 &e" + total + " &f分 · 第 &e" + rankOf(id) + " &f名"));
        if (total % 10 < pt) {
            saveScores();
        }
    }

    /** SG-Yu 报来一条鱼。 */
    void caught(Player p, String zone, String fish, double cm) {
        if (!running || !size() || !zone.equals(zone()) || tooLong(p)) {
            return;
        }
        UUID id = p.getUniqueId();
        names.put(id, p.getName());
        caught.merge(id, 1, Integer::sum);
        int mm = (int) Math.round(cm * 10);
        if (mm <= scores.getOrDefault(id, 0)) {
            return;
        }
        scores.put(id, mm);
        bestFish.put(id, fish);
        saveScores();
        p.sendMessage(Text.c("&b[钓鱼大赛] &f你最大的一条变成了 &e" + fish + " " + show(mm) + "&f，现在第 &e" + rankOf(id) + " &f名。"));
    }

    /** 在同一个地方钓太久，不计分。 */
    private boolean tooLong(Player p) {
        UUID id = p.getUniqueId();
        long now = System.currentTimeMillis();
        Location here = p.getLocation();
        Location s = spot.get(id);
        if (s == null || s.getWorld() != here.getWorld() || s.distanceSquared(here) > 9) {
            spot.put(id, here.clone());
            spotSince.put(id, now);
            afkWarned.remove(id);
        }
        long afk = cfg().getLong("afk-minutes", 30) * 60_000L;
        if (now - spotSince.get(id) > afk) {
            if (afkWarned.put(id, true) == null) {
                p.sendMessage(Text.c("&b[钓鱼大赛] &c你在同一个地方钓太久了，挪个位置才继续计分（防挂机）。"));
            }
            return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ 界面

    ItemStack icon(Player p) {
        List<String> lore = new ArrayList<>();
        String time = "&f每天 &e" + cfg().getString("start", "20:00") + "~" + cfg().getString("end", "22:00");
        if (size()) {
            lore.add(time + " &f比谁的一条最大");
            lore.add("&f今晚比：&b" + zoneName() + "&f，每天换一种水域");
            lore.add("&f前三名拿金币和宝石，在这种水里钓满 " + cfg().getInt("participation-min-fish", 10) + " 条有参与奖");
        } else {
            lore.add(time + " &f在任何地方钓鱼都算分");
            lore.add("&f鳕鱼 1 · 鲑鱼 2 · 热带鱼/河豚 5 · 宝藏 10");
            lore.add("&f前三名拿金币，钓满 " + cfg().getInt("participation-min-score", 20) + " 分有参与奖");
        }
        lore.add("");
        lore.add("&f状态：&e" + stateText());
        if (running) {
            lore.add(size() && score(p.getUniqueId()) <= 0 ? "&f我最大的：&7还没有，去" + zoneName() + "钓一条"
                    : (size() ? "&f我最大的：&a" + fish(p.getUniqueId()) : "&f我的分数：&a") + show(score(p.getUniqueId())) + " &7（第 " + rankOf(p.getUniqueId()) + " 名）");
        }
        lore.add("&e点击查看排行");
        return Text.icon(Material.FISHING_ROD, "&b&l钓鱼大赛", lore, running);
    }

    void open(Player p) {
        QuestPlugin.Holder h = new QuestPlugin.Holder("fishing", "");
        Inventory inv = Bukkit.createInventory(h, 27, Text.c("&8钓鱼大赛"));
        h.inv = inv;
        for (int i = 0; i < 27; i++) {
            inv.setItem(i, Text.icon(Material.LIGHT_BLUE_STAINED_GLASS_PANE, "&r", List.of(), false));
        }
        inv.setItem(4, icon(p));
        List<String> now = new ArrayList<>();
        for (int i = 1; i <= 10; i++) {
            String s = top(i);
            if (!s.isEmpty()) {
                now.add("&e" + i + ". &f" + s);
            }
        }
        if (now.isEmpty()) {
            now.add(running ? "&7还没人钓到鱼" : "&7比赛还没开始");
        }
        inv.setItem(11, Text.icon(Material.TROPICAL_FISH, "&b&l本场排行", now, running));
        List<String> last = new ArrayList<>();
        for (int i = 1; i <= 3; i++) {
            String s = lastTop(i);
            last.add("&e" + i + ". &f" + (s.isEmpty() ? "&8无" : s));
        }
        inv.setItem(15, Text.icon(Material.GOLD_INGOT, "&6&l上一场前三", last, false));
        ConfigurationSection pts = cfg().getConfigurationSection("points");
        List<String> rule = new ArrayList<>();
        if (size()) {
            rule.add("&f比谁在当天那种水域里钓到的一条最大");
            rule.add("&f今晚：&b" + zoneName() + "&f，别的水里钓的不算");
            rule.add("&f各种水在哪、有哪些鱼：&e/yutu");
        } else {
            if (pts != null) {
                for (String k : pts.getKeys(false)) {
                    rule.add("&f" + zh(k) + " &e" + pts.getInt(k) + " 分");
                }
            }
            rule.add("&f宝藏（附魔书、鹦鹉螺壳、命名牌、鞍、附魔弓/钓竿等）&e" + cfg().getInt("treasure-points", 10) + " 分");
            rule.add("&f垃圾 0 分");
        }
        rule.add("&7同一位置连续钓 " + cfg().getLong("afk-minutes", 30) + " 分钟以上不计分");
        inv.setItem(13, Text.icon(Material.BOOK, "&f&l计分规则", rule, false));
        inv.setItem(18, Text.icon(Material.ARROW, "&f&l返回", List.of(), false));
        h.slots.put(18, "main");
        inv.setItem(26, Text.icon(Material.BARRIER, "&c&l关闭", List.of(), false));
        h.slots.put(26, "close");
        p.openInventory(inv);
    }

    private static String zh(String mat) {
        return switch (mat.toUpperCase(Locale.ROOT)) {
            case "COD" -> "鳕鱼";
            case "SALMON" -> "鲑鱼";
            case "TROPICAL_FISH" -> "热带鱼";
            case "PUFFERFISH" -> "河豚";
            default -> mat;
        };
    }
}
