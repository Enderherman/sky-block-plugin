package pw.mc1800.sg.shop;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 回收核心：个人递减 × 全服动态 × 全局系数，零头累计，异常自动停收。只在主线程调用。 */
final class Recycler {

    record Line(Catalog.Group group, double qty, double value) {
    }

    record Sale(List<ItemStack> rejected, List<Line> lines, int payout, double fee, String error) {
    }

    private final ShopPlugin plugin;
    private Catalog catalog;
    private Pricing pricing;
    private double recoverHours;
    private double globalFactor;
    private double remoteFee;

    private final Map<UUID, ShopStore.PlayerRow> players = new ConcurrentHashMap<>();
    private final Map<String, Double> dynamic = new HashMap<>();
    private final Set<String> paused = new HashSet<>();
    private final Map<String, Double> todayQty = new HashMap<>();
    private Map<String, Double> avg7 = Map.of();
    private int active7;
    private LocalDate firstDay;
    private LocalDate statsDay;

    Recycler(ShopPlugin plugin) {
        this.plugin = plugin;
    }

    void configure(Catalog catalog, Pricing pricing, double recoverHours, double globalFactor, double remoteFee) {
        this.catalog = catalog;
        this.pricing = pricing;
        this.recoverHours = recoverHours;
        this.globalFactor = globalFactor;
        this.remoteFee = remoteFee;
    }

    Catalog catalog() {
        return catalog;
    }

    Pricing pricing() {
        return pricing;
    }

    double globalFactor() {
        return globalFactor;
    }

    void setGlobalFactor(double f) {
        this.globalFactor = f;
    }

    /** 不在主城时的回收手续费比例，算上公会减免。 */
    double remoteFee(Player p) {
        return remoteFee * guildFee(p);
    }

    /** SG-Guild 按公会等级写在玩家身上的手续费倍数：1 = 照收，0 = 全免。 */
    static double guildFee(Player p) {
        return p.hasMetadata("sgguild_fee") ? Math.clamp(p.getMetadata("sgguild_fee").getFirst().asDouble(), 0, 1) : 1;
    }

    Set<String> paused() {
        return paused;
    }

    int active7() {
        return active7;
    }

    // ---------- 玩家数据 ----------

    void load(Player p) {
        UUID id = p.getUniqueId();
        plugin.store().loadPlayer(id, p.getName()).whenComplete((row, err) -> {
            if (err != null) {
                plugin.store().db().logError("读取 " + p.getName() + " 的回收数据", err);
                return;
            }
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (Bukkit.getPlayer(id) != null) {
                    players.put(id, row);
                }
            });
        });
    }

    void unload(UUID id) {
        players.remove(id);
    }

    boolean loaded(UUID id) {
        return players.containsKey(id);
    }

    private double fatigueNow(ShopStore.PlayerRow row, Catalog.Group g, long now) {
        if (row == null) {
            return 0;
        }
        ShopStore.Fat f = row.fatigue.get(g.id);
        if (f == null) {
            return 0;
        }
        return Pricing.recover(f.fatigue(), g.quotaItems(), now - f.updatedMs(), recoverHours);
    }

    double dynamicOf(Catalog.Group g) {
        return g.dynamic ? dynamic.getOrDefault(g.id, 1.0) : 1.0;
    }

    /** 这个玩家现在卖这组物品，每「单位」能拿多少（已含所有系数，不含远程手续费）。 */
    double unitPriceNow(UUID id, Catalog.Group g) {
        double f = fatigueNow(players.get(id), g, System.currentTimeMillis());
        return g.price * pricing.factorAt(f, g.quotaItems()) * dynamicOf(g) * globalFactor;
    }

    /** 满价还能卖多少「单位」；不递减的组返回 -1。 */
    double fullLeftUnits(UUID id, Catalog.Group g) {
        if (!g.decay || pricing.isFlat()) {
            return -1;
        }
        double f = fatigueNow(players.get(id), g, System.currentTimeMillis());
        return Math.max(0, g.quotaItems() - f) / g.unit;
    }

    // ---------- 卖 ----------

    Sale sell(Player p, List<ItemStack> items, boolean remote) {
        ShopStore.PlayerRow row = players.get(p.getUniqueId());
        if (row == null) {
            return new Sale(items, List.of(), 0, 0, "loading");
        }
        if (!plugin.economy().available()) {
            return new Sale(items, List.of(), 0, 0, "economy");
        }
        long now = System.currentTimeMillis();
        List<ItemStack> rejected = new ArrayList<>();
        Map<String, Double> fat = new HashMap<>();
        Map<Catalog.Group, double[]> acc = new LinkedHashMap<>();
        double total = 0;
        for (ItemStack it : items) {
            Catalog.Match m = catalog.match(it);
            if (m == null || paused.contains(m.group().id)) {
                rejected.add(it);
                continue;
            }
            Catalog.Group g = m.group();
            double qty = it.getAmount() * m.count();
            double f = fat.computeIfAbsent(g.id, k -> fatigueNow(row, g, now));
            double v = pricing.value(f, qty, g.quotaItems(), g.pricePerItem() * m.priceMult()) * dynamicOf(g) * globalFactor;
            fat.put(g.id, f + qty);
            double[] a = acc.computeIfAbsent(g, k -> new double[2]);
            a[0] += qty;
            a[1] += v;
            total += v;
        }
        if (acc.isEmpty()) {
            return new Sale(rejected, List.of(), 0, 0, null);
        }
        double fee = remote ? total * remoteFee(p) : 0;
        double gross = total - fee + row.remainder;
        int payout = (int) Math.floor(gross + 1e-9);
        double newRem = Math.max(0, gross - payout);
        if (payout > 0 && !plugin.economy().deposit(p, payout)) {
            List<ItemStack> all = new ArrayList<>(items);
            return new Sale(all, List.of(), 0, 0, "deposit");
        }
        row.remainder = newRem;
        Map<String, ShopStore.Fat> changed = new HashMap<>();
        List<Line> lines = new ArrayList<>();
        List<ShopStore.SellRow> rows = new ArrayList<>();
        LocalDate today = plugin.today();
        rollDay(today);
        for (Map.Entry<Catalog.Group, double[]> e : acc.entrySet()) {
            Catalog.Group g = e.getKey();
            ShopStore.Fat nf = new ShopStore.Fat(fat.get(g.id), now);
            row.fatigue.put(g.id, nf);
            changed.put(g.id, nf);
            double share = total <= 0 ? 0 : fee * e.getValue()[1] / total;
            lines.add(new Line(g, e.getValue()[0], e.getValue()[1]));
            rows.add(new ShopStore.SellRow(p.getUniqueId(), p.getName(), g.id, e.getValue()[0], e.getValue()[1], share, remote));
            todayQty.merge(g.id, e.getValue()[0], Double::sum);
        }
        plugin.store().saveSale(p.getUniqueId(), newRem, changed, rows, today)
                .exceptionally(err -> {
                    plugin.store().db().logError("写回收记录（" + p.getName() + "，已付 " + payout + "）", err);
                    return null;
                });
        for (Catalog.Group g : acc.keySet()) {
            checkAnomaly(g);
        }
        return new Sale(rejected, lines, payout, fee, null);
    }

    // ---------- 动态价与异常 ----------

    private void rollDay(LocalDate today) {
        if (statsDay == null || !statsDay.equals(today)) {
            todayQty.clear();
            statsDay = today;
        }
    }

    /** 异步拿统计，回主线程更新动态系数。 */
    void refreshStats() {
        LocalDate today = plugin.today();
        plugin.store().stats(today).whenComplete((s, err) -> {
            if (err != null) {
                plugin.store().db().logError("读取回收统计", err);
                return;
            }
            Bukkit.getScheduler().runTask(plugin, () -> applyStats(s, today));
        });
        plugin.store().loadPaused().whenComplete((set, err) -> {
            if (err == null) {
                Bukkit.getScheduler().runTask(plugin, () -> {
                    paused.clear();
                    paused.addAll(set);
                });
            }
        });
    }

    private void applyStats(ShopStore.Stats s, LocalDate today) {
        rollDay(today);
        avg7 = s.avg7();
        active7 = s.active7();
        firstDay = s.firstDay();
        for (Map.Entry<String, Double> e : s.today().entrySet()) {
            todayQty.merge(e.getKey(), e.getValue(), Math::max);
        }
        Settings st = plugin.settings();
        dynamic.clear();
        if (!st.dynamicEnabled || historyDays(today) < st.dynamicStartAfterDays) {
            return;
        }
        for (Catalog.Group g : catalog.groups()) {
            if (!g.dynamic) {
                continue;
            }
            double baseline = Math.max(1, active7) * g.quotaUnits * g.unit * st.dynamicBaselineFactor;
            double avg = s.avg3().getOrDefault(g.id, 0.0);
            dynamic.put(g.id, Pricing.dynamic(baseline, avg, st.dynamicMin, st.dynamicMax));
        }
    }

    long historyDays(LocalDate today) {
        return firstDay == null ? 0 : ChronoUnit.DAYS.between(firstDay, today);
    }

    private void checkAnomaly(Catalog.Group g) {
        Settings st = plugin.settings();
        if (!st.anomalyEnabled || paused.contains(g.id) || historyDays(plugin.today()) < 7) {
            return;
        }
        double avg = avg7.getOrDefault(g.id, 0.0);
        double today = todayQty.getOrDefault(g.id, 0.0);
        double floor = st.anomalyMinQuota * Math.max(1, g.quotaUnits * g.unit);
        if (avg <= 0 || today < floor || today < st.anomalyRatio * avg) {
            return;
        }
        String reason = String.format("今天全服已回收 %s 个，是近 7 天日均 %s 的 %.1f 倍",
                Catalog.fmt(Math.round(today)), Catalog.fmt(Math.round(avg)), today / avg);
        pause(g, reason);
        plugin.notifyAdmins("&c[回收] &f" + g.name + " &c已自动暂停回收：" + reason + "。查完用 &f/sgshop resume " + g.id + " &c恢复");
        plugin.getLogger().warning("回收自动暂停 " + g.id + "：" + reason);
    }

    void pause(Catalog.Group g, String reason) {
        paused.add(g.id);
        plugin.store().setPaused(g.id, reason, true).exceptionally(err -> {
            plugin.store().db().logError("记录暂停 " + g.id, err);
            return null;
        });
    }

    void resume(String id) {
        paused.remove(id);
        plugin.store().setPaused(id, "", false).exceptionally(err -> {
            plugin.store().db().logError("取消暂停 " + id, err);
            return null;
        });
    }
}
