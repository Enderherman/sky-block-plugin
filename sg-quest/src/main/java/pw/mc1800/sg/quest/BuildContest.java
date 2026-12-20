package pw.mc1800.sg.quest;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** 每周地皮建筑评选：玩家 /p rate 打分，每周日 20:00 按平均分结算前三名，然后清空分数开始下一期。 */
final class BuildContest {

    private final QuestPlugin pl;
    private List<PlotHook.Entry> cache = List.of();
    private long cacheAt;

    BuildContest(QuestPlugin pl) {
        this.pl = pl;
    }

    private ConfigurationSection cfg() {
        ConfigurationSection s = pl.getConfig().getConfigurationSection("build-contest");
        return s == null ? new org.bukkit.configuration.MemoryConfiguration() : s;
    }

    boolean enabled() {
        return cfg().getBoolean("enabled", true) && Bukkit.getPluginManager().isPluginEnabled("PlotSquared");
    }

    void reload() {
        cacheAt = 0;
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

    void tick() {
        if (!enabled()) {
            return;
        }
        long latest = latestSettle().toInstant().toEpochMilli();
        long last = pl.state.getLong("build.last-settle", 0);
        if (last == 0) {
            pl.state.set("build.last-settle", latest);
            pl.saveState();
            return;
        }
        if (latest > last) {
            pl.getLogger().info(settle(false));
        }
    }

    List<PlotHook.Entry> ranking() {
        if (!enabled()) {
            return List.of();
        }
        if (System.currentTimeMillis() - cacheAt < 30_000L) {
            return cache;
        }
        int min = cfg().getInt("min-raters", 3);
        List<PlotHook.Entry> l = new ArrayList<>();
        try {
            for (PlotHook.Entry e : PlotHook.rated(cfg().getString("world", "jianzhu"))) {
                if (e.raters() >= min) {
                    l.add(e);
                }
            }
        } catch (Throwable t) {
            pl.getLogger().warning("读取地皮评分失败：" + t);
        }
        l.sort(Comparator.comparingDouble(PlotHook.Entry::avg).reversed()
                .thenComparing(Comparator.comparingInt(PlotHook.Entry::raters).reversed()));
        cache = l;
        cacheAt = System.currentTimeMillis();
        return l;
    }

    static String owner(PlotHook.Entry e) {
        OfflinePlayer op = Bukkit.getOfflinePlayer(e.owner());
        return op.getName() == null ? "?" : op.getName();
    }

    String settle(boolean manual) {
        cacheAt = 0;
        List<PlotHook.Entry> r = ranking();
        List<String> hist = new ArrayList<>(pl.state.getStringList("build.history"));
        List<String> week = new ArrayList<>();
        String date = latestSettle().toLocalDate().toString();
        if (r.isEmpty()) {
            QuestPlugin.broadcast("&d[建筑评选] &f本周没有地皮被 " + cfg().getInt("min-raters", 3) + " 人以上打分，轮空。下周继续，去 &e/p rate &f给喜欢的地皮打分吧！");
        } else {
            QuestPlugin.broadcast("&d[建筑评选] &f本周佳作出炉！");
        }
        for (int i = 0; i < Math.min(3, r.size()); i++) {
            PlotHook.Entry e = r.get(i);
            String nm = owner(e);
            new Reward(cfg().getConfigurationSection("rewards." + (i + 1))).giveOffline(pl, Bukkit.getOfflinePlayer(e.owner()));
            QuestPlugin.broadcast("&d[建筑评选] &f第 &6" + (i + 1) + " &f名：&e" + nm + " &f平均 &6" + String.format("%.1f", e.avg())
                    + " &f分（" + e.raters() + " 人打分）");
            Location h = e.home();
            String loc = h == null ? "" : h.getWorld().getName() + "," + h.getX() + "," + h.getY() + "," + h.getZ() + "," + h.getYaw();
            week.add(date + "|" + (i + 1) + "|" + nm + "|" + String.format("%.1f", e.avg()) + "|" + e.raters() + "|" + loc);
        }
        hist.addAll(0, week);
        while (hist.size() > 60) {
            hist.remove(hist.size() - 1);
        }
        pl.state.set("build.history", hist);
        pl.state.set("build.last-week", week);
        pl.state.set("build.last-settle", latestSettle().toInstant().toEpochMilli());
        pl.saveState();
        int cleared = 0;
        if (cfg().getBoolean("clear-ratings", true)) {
            try {
                cleared = PlotHook.clearRatings(cfg().getString("world", "jianzhu"));
            } catch (Throwable t) {
                pl.getLogger().warning("清空评分失败：" + t);
            }
        }
        cacheAt = 0;
        return "建筑评选结算" + (manual ? "（手动）" : "") + "：上榜 " + week.size() + "，清空 " + cleared + " 块地皮的评分";
    }

    String preview() {
        cacheAt = 0;
        StringBuilder b = new StringBuilder("建筑评选当前排名（至少 " + cfg().getInt("min-raters", 3) + " 人打分）：");
        int i = 1;
        for (PlotHook.Entry e : ranking()) {
            b.append("\n ").append(i++).append(". ").append(owner(e)).append(" ").append(e.id())
                    .append(" 平均 ").append(String.format("%.2f", e.avg())).append(" / ").append(e.raters()).append(" 人");
            if (i > 10) {
                break;
            }
        }
        return b.toString();
    }

    /** 第 n 名「名字 平均分」 */
    String top(int n) {
        List<PlotHook.Entry> r = ranking();
        if (n < 1 || n > r.size()) {
            return "";
        }
        PlotHook.Entry e = r.get(n - 1);
        return owner(e) + " " + String.format("%.1f", e.avg()) + " 分";
    }

    String last(int n) {
        List<String> w = pl.state.getStringList("build.last-week");
        if (n < 1 || n > w.size()) {
            return "";
        }
        String[] a = w.get(n - 1).split("\\|");
        return a[2] + " " + a[3] + " 分";
    }

    // ------------------------------------------------------------------ 界面

    ItemStack icon(Player p) {
        List<String> lore = new ArrayList<>();
        lore.add("&f每周一期：站在别人地皮上 &e/p rate 1~10 &f打分");
        lore.add("&f每周日 " + cfg().getString("settle-time", "20:00") + " 结算，平均分前三拿金币");
        lore.add("&f至少 " + cfg().getInt("min-raters", 3) + " 人打过分才上榜");
        lore.add("");
        lore.add("&f离结算还有 &e" + Text.dur(nextSettle() - System.currentTimeMillis()));
        lore.add("&e点击查看排行、参观佳作");
        return Text.icon(Material.BRICKS, "&d&l每周建筑评选", lore, false);
    }

    void open(Player p) {
        QuestPlugin.Holder h = new QuestPlugin.Holder("contest", "");
        Inventory inv = Bukkit.createInventory(h, 27, Text.c("&8每周建筑评选"));
        h.inv = inv;
        for (int i = 0; i < 27; i++) {
            inv.setItem(i, Text.icon(Material.MAGENTA_STAINED_GLASS_PANE, "&r", List.of(), false));
        }
        inv.setItem(4, icon(p));
        List<PlotHook.Entry> r = ranking();
        Material[] medals = {Material.GOLD_BLOCK, Material.IRON_BLOCK, Material.COPPER_BLOCK};
        for (int i = 0; i < 3; i++) {
            int slot = 10 + i;
            if (i < r.size()) {
                PlotHook.Entry e = r.get(i);
                inv.setItem(slot, Text.icon(medals[i], "&e本周第 " + (i + 1) + " 名：&f" + owner(e), List.of(
                        "&f平均 &6" + String.format("%.1f", e.avg()) + " &f分 · " + e.raters() + " 人打分",
                        "&7地皮 " + e.id(), "", "&e点击去参观"), false));
                h.slots.put(slot, "cur:" + i);
            } else {
                inv.setItem(slot, Text.icon(Material.GLASS, "&7本周第 " + (i + 1) + " 名：虚位以待", List.of(), false));
            }
        }
        List<String> w = pl.state.getStringList("build.last-week");
        for (int i = 0; i < 3; i++) {
            int slot = 14 + i;
            if (i < w.size()) {
                String[] a = w.get(i).split("\\|");
                inv.setItem(slot, Text.icon(Material.PLAYER_HEAD, "&6上周第 " + a[1] + " 名：&f" + a[2], List.of(
                        "&f平均 &6" + a[3] + " &f分 · " + a[4] + " 人打分", "&7" + a[0] + " 结算", "", "&e点击去参观"), false));
                h.slots.put(slot, "last:" + i);
            } else {
                inv.setItem(slot, Text.icon(Material.GLASS, "&7上周第 " + (i + 1) + " 名：无", List.of(), false));
            }
        }
        inv.setItem(22, Text.icon(Material.NETHER_STAR, "&e&l怎么打分", List.of(
                "&f1. 去建筑世界逛别人的地皮（&e/p visit 玩家名&f）",
                "&f2. 站在地皮上输入 &e/p rate 1~10",
                "&f3. 不能给自己打，每块地皮每周一次",
                "&7也可以用菜单「地皮管理」里的打分按钮"), false));
        inv.setItem(18, Text.icon(Material.ARROW, "&f&l返回", List.of(), false));
        h.slots.put(18, "main");
        inv.setItem(26, Text.icon(Material.BARRIER, "&c&l关闭", List.of(), false));
        h.slots.put(26, "close");
        p.openInventory(inv);
    }

    void click(Player p, String act) {
        Location to = null;
        if (act.startsWith("cur:")) {
            int i = Integer.parseInt(act.substring(4));
            List<PlotHook.Entry> r = ranking();
            if (i < r.size()) {
                to = r.get(i).home();
            }
        } else if (act.startsWith("last:")) {
            int i = Integer.parseInt(act.substring(5));
            List<String> w = pl.state.getStringList("build.last-week");
            if (i < w.size()) {
                String[] a = w.get(i).split("\\|");
                if (a.length > 5 && !a[5].isEmpty()) {
                    String[] l = a[5].split(",");
                    World world = Bukkit.getWorld(l[0]);
                    if (world != null) {
                        to = new Location(world, Double.parseDouble(l[1]), Double.parseDouble(l[2]), Double.parseDouble(l[3]),
                                Float.parseFloat(l[4]), 0f);
                    }
                }
            }
        }
        if (to != null) {
            p.closeInventory();
            p.teleportAsync(to);
            p.sendMessage(Text.c("&d[建筑评选] &f欢迎参观！喜欢就 &e/p rate &f打个分。"));
        }
    }
}
