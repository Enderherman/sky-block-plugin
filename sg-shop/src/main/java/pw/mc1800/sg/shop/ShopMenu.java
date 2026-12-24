package pw.mc1800.sg.shop;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Logger;

/** 系统商店（shop.yml）：普通物品、刷怪笼、限时增益。 */
final class ShopMenu implements Listener {

    enum Kind { ITEM, SPAWNER, HASTE, XPBOOST, FLY }

    static boolean timed(Kind k) {
        return k == Kind.HASTE || k == Kind.XPBOOST || k == Kind.FLY;
    }

    record Offer(String id, Kind kind, Material material, int amount, double price, String name, List<String> lore,
                 EntityType entity, int minutes, int maxMinutes, int openDay, boolean bulk, String group, String category) {
    }

    /** 分类下的小类（第 2 行的页签）。 */
    record Sub(String id, String name, Material icon) {
    }

    record Category(String id, String name, Material icon, Material pane, List<String> desc, List<Sub> subs,
                    List<Offer> offers) {
        List<Offer> in(String sub) {
            if (sub == null || subs.isEmpty()) {
                return offers;
            }
            List<Offer> out = new ArrayList<>();
            for (Offer o : offers) {
                if (sub.equals(o.group())) {
                    out.add(o);
                }
            }
            return out;
        }

        Sub sub(String id) {
            for (Sub s : subs) {
                if (s.id().equals(id)) {
                    return s;
                }
            }
            return null;
        }
    }

    static final NamespacedKey SPAWNER_KEY = new NamespacedKey("sgshop", "spawner");

    private final ShopPlugin plugin;
    private final Map<String, Category> categories = new LinkedHashMap<>();

    ShopMenu(ShopPlugin plugin) {
        this.plugin = plugin;
    }

    void load(YamlConfiguration yml, Logger log) {
        categories.clear();
        ConfigurationSection cs = yml.getConfigurationSection("categories");
        if (cs == null) {
            return;
        }
        for (String id : cs.getKeys(false)) {
            ConfigurationSection s = cs.getConfigurationSection(id);
            if (s == null) {
                continue;
            }
            List<Sub> subs = new ArrayList<>();
            ConfigurationSection gs = s.getConfigurationSection("groups");
            if (gs != null) {
                for (String gid : gs.getKeys(false)) {
                    Material gi = Material.matchMaterial(gs.getString(gid + ".icon", "CHEST"));
                    subs.add(new Sub(gid, gs.getString(gid + ".name", gid), gi == null ? Material.CHEST : gi));
                }
            }
            List<Offer> offers = new ArrayList<>();
            for (Map<?, ?> m : s.getMapList("items")) {
                try {
                    Offer o = parse(m, id);
                    if (!subs.isEmpty() && subs.stream().noneMatch(x -> x.id().equals(o.group()))) {
                        log.warning("shop.yml " + id + "：" + o.id() + " 的 group 不在 groups 里，放到第一个小类");
                        offers.add(new Offer(o.id(), o.kind(), o.material(), o.amount(), o.price(), o.name(), o.lore(),
                                o.entity(), o.minutes(), o.maxMinutes(), o.openDay(), o.bulk(), subs.getFirst().id(), id));
                    } else {
                        offers.add(o);
                    }
                } catch (RuntimeException e) {
                    log.warning("shop.yml " + id + "：有一项写错了（" + e.getMessage() + "），已跳过：" + m);
                }
            }
            Material icon = Material.matchMaterial(s.getString("icon", "CHEST"));
            Material pane = Material.matchMaterial(s.getString("color", "LIGHT_BLUE").toUpperCase(Locale.ROOT) + "_STAINED_GLASS_PANE");
            categories.put(id, new Category(id, s.getString("name", id), icon == null ? Material.CHEST : icon,
                    pane == null ? Material.LIGHT_BLUE_STAINED_GLASS_PANE : pane, s.getStringList("desc"), subs, offers));
        }
    }

    /** 烟花火箭的飞行时间（shop.yml 里商品写 flight: 3），按商品 id 存。 */
    static final Map<String, Integer> FLIGHT = new java.util.concurrent.ConcurrentHashMap<>();

    /** 按商品造出实际给玩家的物品（烟花带飞行时间）。 */
    static ItemStack stackOf(Offer o, int amount) {
        ItemStack it = new ItemStack(o.material(), amount);
        Integer f = FLIGHT.get(o.id());
        if (f != null && it.getItemMeta() instanceof org.bukkit.inventory.meta.FireworkMeta fm) {
            fm.setPower(Math.max(0, Math.min(127, f)));
            it.setItemMeta(fm);
        }
        return it;
    }

    private static Offer parse(Map<?, ?> m, String category) {
        String id = str(m, "id", null);
        if (id == null) {
            throw new IllegalArgumentException("缺 id");
        }
        if (m.get("flight") != null) {
            FLIGHT.put(id, num(m, "flight", 1));
        } else {
            FLIGHT.remove(id);
        }
        Kind kind = Kind.valueOf(str(m, "type", "item").toUpperCase(Locale.ROOT));
        String matName = str(m, "material", kind == Kind.SPAWNER ? "SPAWNER" : kind == Kind.HASTE ? "GOLDEN_PICKAXE"
                : kind == Kind.XPBOOST ? "EXPERIENCE_BOTTLE" : kind == Kind.FLY ? "FEATHER" : null);
        Material mat = matName == null ? null : Material.matchMaterial(matName);
        if (mat == null) {
            throw new IllegalArgumentException("material 不认识：" + matName);
        }
        EntityType et = null;
        if (kind == Kind.SPAWNER) {
            et = EntityType.valueOf(str(m, "entity", "ZOMBIE").toUpperCase(Locale.ROOT));
        }
        List<String> lore = new ArrayList<>();
        Object lo = m.get("lore");
        if (lo instanceof List<?> l) {
            for (Object o : l) {
                lore.add(String.valueOf(o));
            }
        }
        return new Offer(id, kind, mat, num(m, "amount", 1), dbl(m, "price", 0), str(m, "name", null), lore, et,
                num(m, "minutes", 30), num(m, "max-minutes", 180), num(m, "open-day", 0),
                Boolean.parseBoolean(str(m, "bulk", kind == Kind.ITEM ? "true" : "false")), str(m, "group", null), category);
    }

    private static String str(Map<?, ?> m, String k, String def) {
        Object o = m.get(k);
        return o == null ? def : o.toString();
    }

    private static int num(Map<?, ?> m, String k, int def) {
        Object o = m.get(k);
        return o == null ? def : (int) Double.parseDouble(o.toString());
    }

    private static double dbl(Map<?, ?> m, String k, double def) {
        Object o = m.get(k);
        return o == null ? def : Double.parseDouble(o.toString());
    }

    // ---------- 界面 ----------
    // 54 格：第 1 行大分类；第 2 行小类页签（分类没有小类时是分类颜色的指示条）；第 3~5 行商品（每页 27 个）；
    // 第 6 行：上一页、搜索、回收价目表、余额、回收箱、返回菜单、下一页。
    // 点商品进确认界面加减数量；Shift+点击直接按一组（64 个）进确认界面。

    private static final int PAGE = 27;
    private static final int S_PREV = 45;
    private static final int S_SEARCH = 46;
    private static final int S_PRICES = 47;
    private static final int S_BAL = 49;
    private static final int S_SELL = 51;
    private static final int S_MENU = 52;
    private static final int S_NEXT = 53;

    private static final class Holder implements InventoryHolder {
        Inventory inv;
        String category;
        String sub;
        String search;
        int page;
        final Map<Integer, String> catSlots = new LinkedHashMap<>();
        final Map<Integer, String> subSlots = new LinkedHashMap<>();
        final Map<Integer, Offer> offers = new LinkedHashMap<>();

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    private static final class ConfirmHolder implements InventoryHolder {
        Inventory inv;
        Offer offer;
        Holder back;
        int times = 1;

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    Category category(String id) {
        if (id == null) {
            return null;
        }
        Category c = categories.get(id);
        if (c != null) {
            return c;
        }
        for (Category x : categories.values()) {
            if (plain(x.name()).equals(id)) {
                return x;
            }
        }
        return null;
    }

    void open(Player p, String category) {
        open(p, category, null, 0);
    }

    /** category 可以是 id 或中文名；sub 为 null 时用第一个小类。 */
    void open(Player p, String category, String sub, int page) {
        Category cur = category(category);
        if (cur == null && !categories.isEmpty()) {
            cur = categories.values().iterator().next();
        }
        Holder h = new Holder();
        h.category = cur == null ? null : cur.id();
        if (cur != null && !cur.subs().isEmpty()) {
            h.sub = cur.sub(sub) != null ? sub : cur.subs().getFirst().id();
        }
        String title = cur == null ? "" : plain(cur.name());
        if (cur != null && h.sub != null) {
            title += " · " + plain(cur.sub(h.sub).name());
        }
        build(p, h, title, cur == null ? List.of() : cur.in(h.sub), page);
    }

    /** 按名字搜索全部商品。 */
    void openSearch(Player p, String query, int page) {
        Holder h = new Holder();
        h.search = query.trim();
        build(p, h, "搜索「" + h.search + "」", search(h.search), page);
    }

    List<Offer> search(String q) {
        String k = q.trim().toLowerCase(Locale.ROOT);
        List<Offer> out = new ArrayList<>();
        if (k.isEmpty()) {
            return out;
        }
        for (Category c : categories.values()) {
            for (Offer o : c.offers()) {
                String hay = (plain(nameOf(o)) + " " + o.id() + " " + o.material().name()).toLowerCase(Locale.ROOT);
                Sub s = c.sub(o.group());
                if (hay.contains(k) || (s != null && plain(s.name()).contains(k)) || plain(c.name()).contains(k)) {
                    out.add(o);
                }
            }
        }
        return out;
    }

    private void build(Player p, Holder h, String title, List<Offer> list, int page) {
        h.inv = Bukkit.createInventory(h, 54, Text.color(Text.fill(
                plugin.getConfig().getString("gui.shop-title", "&8系统商店 &7» &0{category}"), "{category}", title)));
        Category cur = h.category == null ? null : categories.get(h.category);
        Material accent = cur == null ? Material.LIGHT_BLUE_STAINED_GLASS_PANE : cur.pane();

        // 第 1 行：大分类
        List<Category> cats = new ArrayList<>(categories.values());
        int n = Math.min(9, cats.size());
        int start = (9 - n) / 2;
        for (int i = 0; i < n; i++) {
            Category c = cats.get(i);
            boolean sel = c.id().equals(h.category);
            List<String> lore = new ArrayList<>();
            for (String d : c.desc()) {
                lore.add("&f" + d);
            }
            if (!c.desc().isEmpty()) {
                lore.add("");
            }
            lore.add("&f共 &e" + c.offers().size() + " &f件商品");
            lore.add(sel ? "&a▶ 正在查看" : "&e▶ 点击切换");
            ItemStack it = RecycleGui.icon(c.icon(), (sel ? "&e&l» " : "") + c.name() + (sel ? " &e&l«" : ""), lore);
            if (sel) {
                glow(it);
            }
            h.inv.setItem(start + i, it);
            h.catSlots.put(start + i, c.id());
        }
        for (int i = 0; i < 9; i++) {
            if (h.inv.getItem(i) == null) {
                h.inv.setItem(i, pane(Material.WHITE_STAINED_GLASS_PANE, " "));
            }
        }

        // 第 2 行：小类页签 / 指示条 / 搜索信息
        if (h.search != null) {
            for (int i = 9; i < 18; i++) {
                h.inv.setItem(i, pane(Material.YELLOW_STAINED_GLASS_PANE, " "));
            }
            h.inv.setItem(13, RecycleGui.icon(Material.SPYGLASS, "&e&l搜索：&f" + h.search,
                    List.of("&f找到 &e" + list.size() + " &f件商品", "", "&e▶ 点击重新搜索")));
        } else if (cur != null && !cur.subs().isEmpty()) {
            List<Sub> subs = cur.subs();
            int m = Math.min(9, subs.size());
            int st = (9 - m) / 2;
            for (int i = 9; i < 18; i++) {
                h.inv.setItem(i, pane(accent, " "));
            }
            for (int i = 0; i < m; i++) {
                Sub sb = subs.get(i);
                boolean sel = sb.id().equals(h.sub);
                int cnt = cur.in(sb.id()).size();
                ItemStack it = RecycleGui.icon(sb.icon(), (sel ? "&a&l» " : "&f") + plain(sb.name()) + (sel ? " &a&l«" : ""),
                        List.of("&f" + cnt + " 件商品", sel ? "&a▶ 正在查看" : "&e▶ 点击查看"));
                if (sel) {
                    glow(it);
                }
                h.inv.setItem(9 + st + i, it);
                h.subSlots.put(9 + st + i, sb.id());
            }
        } else {
            for (int i = 9; i < 18; i++) {
                h.inv.setItem(i, pane(Material.WHITE_STAINED_GLASS_PANE, " "));
            }
            for (Map.Entry<Integer, String> e : h.catSlots.entrySet()) {
                if (e.getValue().equals(h.category)) {
                    h.inv.setItem(e.getKey() + 9, pane(accent, "&a▲ " + (cur == null ? "" : plain(cur.name()))));
                }
            }
        }

        // 第 3~5 行：商品
        int pages = Math.max(1, (list.size() + PAGE - 1) / PAGE);
        h.page = Math.max(0, Math.min(page, pages - 1));
        for (int i = 0; i < PAGE; i++) {
            int idx = h.page * PAGE + i;
            if (idx >= list.size()) {
                break;
            }
            Offer o = list.get(idx);
            h.inv.setItem(18 + i, display(p, o));
            h.offers.put(18 + i, o);
        }
        if (list.isEmpty() && h.search != null) {
            h.inv.setItem(31, RecycleGui.icon(Material.BARRIER, "&c没有找到", List.of("&f换个字试试，比如「陶瓦」「皮革」「蛋」")));
        }

        // 第 6 行：工具栏
        for (int i = 45; i < 54; i++) {
            h.inv.setItem(i, pane(Material.BLACK_STAINED_GLASS_PANE, " "));
        }
        if (h.page > 0) {
            h.inv.setItem(S_PREV, RecycleGui.icon(Material.ARROW, "&e◀ 上一页", List.of("&f第 " + h.page + "/" + pages + " 页")));
        }
        if (h.page < pages - 1) {
            h.inv.setItem(S_NEXT, RecycleGui.icon(Material.ARROW, "&e下一页 ▶", List.of("&f第 " + (h.page + 2) + "/" + pages + " 页")));
        }
        h.inv.setItem(S_SEARCH, RecycleGui.icon(Material.COMPASS, "&b&l搜索商品",
                List.of("&f在聊天框输入名字找东西", "&f比如：陶瓦、皮革、刷怪笼", "", "&e▶ 点击搜索 &f(/sd 搜 名字)")));
        h.inv.setItem(S_PRICES, RecycleGui.icon(Material.HOPPER, "&a&l回收价目表",
                List.of("&f看看什么东西能卖给系统", "", "&e▶ 点击打开 &f(/hs list)")));
        h.inv.setItem(S_BAL, RecycleGui.icon(Material.SUNFLOWER, "&6&l你的余额",
                List.of("&e" + Catalog.fmt(Math.floor(plugin.economy().balance(p))) + " &f金币", "",
                        "&f左键商品：选数量购买", "&fShift+左键：一次一组")));
        h.inv.setItem(S_SELL, RecycleGui.icon(Material.CHEST, "&a&l打开回收箱",
                List.of("&f把东西放进去，关掉就卖掉", "&f在主城卖免手续费", "", "&e▶ 点击打开 &f(/hs)")));
        h.inv.setItem(S_MENU, RecycleGui.icon(Material.CLOCK, "&f返回主菜单", List.of("&e▶ 点击返回")));
        p.openInventory(h.inv);
    }

    private static String plain(String s) {
        return s == null ? "" : s.replaceAll("&[0-9a-fk-orA-FK-OR]", "");
    }

    private static ItemStack pane(Material m, String name) {
        return RecycleGui.icon(m, name, List.of());
    }

    private static void glow(ItemStack it) {
        ItemMeta meta = it.getItemMeta();
        meta.setEnchantmentGlintOverride(true);
        it.setItemMeta(meta);
    }

    String nameOf(Offer o) {
        return o.name() != null ? o.name() : "&f" + o.material().name().toLowerCase(Locale.ROOT);
    }

    /** 一次最多买几份。 */
    /** 不在免手续费世界（主城）时的购买手续费比例。 */
    double feeRate(Player p) {
        return plugin.settings().freeWorlds.contains(p.getWorld().getName()) ? 0 : Math.max(0, plugin.settings().buyFee) * Recycler.guildFee(p);
    }

    /** 含手续费的单价。 */
    double unitPrice(Player p, Offer o) {
        double r = feeRate(p);
        return r <= 0 ? o.price() : Math.round(o.price() * (1 + r) * 100) / 100.0;
    }

    double cost(Player p, Offer o, int times) {
        return Math.round(unitPrice(p, o) * times * 100) / 100.0;
    }

    int maxTimes(Offer o) {
        return o.bulk() ? Math.max(1, plugin.getConfig().getInt("prompt.max-times", 64)) : 1;
    }

    /** null = 可以买；否则是不能买的原因。 */
    String lockedReason(Offer o) {
        long left = daysUntilOpen(o);
        if (left > 0) {
            return "开服第 " + o.openDay() + " 天开放（还有 " + left + " 天）";
        }
        if (left < 0) {
            return "开服日期未设置，暂不开放";
        }
        return null;
    }

    private String where(Offer o) {
        Category c = categories.get(o.category());
        if (c == null) {
            return "";
        }
        Sub s = c.sub(o.group());
        return plain(c.name()) + (s == null ? "" : " › " + plain(s.name()));
    }

    private ItemStack display(Player p, Offer o) {
        List<String> lore = new ArrayList<>();
        lore.add("&3" + where(o));
        for (String l : o.lore()) {
            lore.add(l.replace("&7", "&f"));
        }
        lore.add("");
        boolean pack = o.kind() == Kind.ITEM && o.amount() > 1;
        if (pack) {
            lore.add("&f每份：&b" + o.amount() + " 个");
        }
        String unit = pack ? "份" : timed(o.kind()) ? "次" : "个";
        lore.add("&f价格：&e" + Catalog.fmt(unitPrice(p, o)) + " &f金币/" + unit);
        if (o.kind() == Kind.ITEM) {
            Catalog.Group g = plugin.recycler().catalog().groupOf(o.material());
            if (g != null) {
                Catalog.Entry e = g.materials.get(o.material());
                double each = g.pricePerItem() * (e == null ? 1 : e.count() * e.priceMult());
                lore.add("&f系统回收：&a" + Catalog.fmt(Math.round(each * 100) / 100.0) + " &f金币/个");
            }
        }
        switch (o.kind()) {
            case HASTE, XPBOOST, FLY -> lore.add("&f每次 +" + o.minutes() + " 分钟，最多叠到 " + o.maxMinutes() + " 分钟");
            default -> {
            }
        }
        lore.add("");
        String why = lockedReason(o);
        if (why != null) {
            lore.add("&c✖ " + why);
        } else {
            lore.add("&a▶ 左键：选数量购买");
            if (maxTimes(o) >= 64) {
                lore.add("&a▶ Shift+左键：一次一组");
            }
        }
        ItemStack it = o.kind() == Kind.SPAWNER ? spawnerIcon(o, lore) : RecycleGui.icon(o.material(), nameOf(o), lore);
        it.setAmount(Math.max(1, Math.min(64, o.kind() == Kind.ITEM ? o.amount() : 1)));
        return it;
    }

    private static ItemStack spawnerIcon(Offer o, List<String> lore) {
        return RecycleGui.icon(Material.SPAWNER, o.name() != null ? o.name() : "&e" + o.entity().name() + " 刷怪笼", lore);
    }

    /** 0 = 已开放；正数 = 还差几天；-1 = 有开放天数但没设开服日期。 */
    private long daysUntilOpen(Offer o) {
        if (o.openDay() <= 0) {
            return 0;
        }
        if (plugin.settings().openDate == null) {
            return -1;
        }
        long day = ChronoUnit.DAYS.between(plugin.settings().openDate, plugin.today()) + 1;
        return Math.max(0, o.openDay() - day);
    }

    private static final int[] DELTAS = {-64, -8, -1, 1, 8, 64};
    private static final int[] DELTA_SLOTS = {10, 11, 12, 14, 15, 16};

    private void openConfirm(Player p, Offer o, Holder back, int times) {
        ConfirmHolder h = new ConfirmHolder();
        h.offer = o;
        h.back = back;
        h.times = Math.max(1, Math.min(maxTimes(o), times));
        h.inv = Bukkit.createInventory(h, 27, Text.color(plugin.getConfig().getString("gui.confirm-title", "&8确认购买")));
        for (int i = 0; i < 27; i++) {
            h.inv.setItem(i, pane(Material.WHITE_STAINED_GLASS_PANE, " "));
        }
        double cost = cost(p, o, h.times);
        double fee = Math.round((cost - o.price() * h.times) * 100) / 100.0;
        double bal = plugin.economy().balance(p);
        boolean pack = o.kind() == Kind.ITEM && o.amount() > 1;
        List<String> lore = new ArrayList<>();
        lore.add("&f购买：&b" + h.times + (pack ? " 份（共 " + o.amount() * h.times + " 个）" : timed(o.kind()) ? " 次" : " 个"));
        lore.add("&f单价：&e" + Catalog.fmt(unitPrice(p, o)) + " &f金币");
        lore.add("&f合计：&e" + Catalog.fmt(cost) + " &f金币");
        if (fee > 0) {
            lore.add("&f手续费：&c" + Catalog.fmt(fee) + " &f金币");
        }
        lore.add("&f余额：" + (bal >= cost ? "&a" : "&c") + Catalog.fmt(Math.floor(bal)) + " &f金币");
        ItemStack show = o.kind() == Kind.SPAWNER ? spawnerIcon(o, lore) : RecycleGui.icon(o.material(), nameOf(o), lore);
        show.setAmount(Math.max(1, Math.min(64, h.times)));
        h.inv.setItem(4, show);
        if (maxTimes(o) > 1) {
            for (int i = 0; i < DELTAS.length; i++) {
                int d = DELTAS[i];
                ItemStack b = RecycleGui.icon(d < 0 ? Material.RED_STAINED_GLASS_PANE : Material.LIME_STAINED_GLASS_PANE,
                        (d < 0 ? "&c" : "&a+") + d, List.of("&f当前 " + h.times + "，最多 " + maxTimes(o)));
                b.setAmount(Math.abs(d));
                h.inv.setItem(DELTA_SLOTS[i], b);
            }
        }
        h.inv.setItem(13, RecycleGui.icon(Material.NAME_TAG, "&f数量：&e" + h.times,
                List.of("&f合计 &e" + Catalog.fmt(cost) + " &f金币")));
        h.inv.setItem(21, RecycleGui.icon(Material.LIME_CONCRETE, "&a&l✔ 确认购买",
                List.of("&f共 &e" + Catalog.fmt(cost) + " &f金币")));
        h.inv.setItem(23, RecycleGui.icon(Material.RED_CONCRETE, "&c&l✖ 返回", List.of("&f不买了，回到商品列表")));
        p.openInventory(h.inv);
    }

    private void reopen(Player p, Holder h) {
        if (h == null) {
            open(p, null);
        } else if (h.search != null) {
            openSearch(p, h.search, h.page);
        } else {
            open(p, h.category, h.sub, h.page);
        }
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) {
            return;
        }
        if (e.getInventory().getHolder() instanceof ConfirmHolder c) {
            e.setCancelled(true);
            int s = e.getRawSlot();
            for (int i = 0; i < DELTA_SLOTS.length; i++) {
                if (s == DELTA_SLOTS[i] && maxTimes(c.offer) > 1) {
                    int t = c.times + DELTAS[i];
                    Bukkit.getScheduler().runTask(plugin, () -> openConfirm(p, c.offer, c.back, t));
                    return;
                }
            }
            if (s == 21) {
                Bukkit.getScheduler().runTask(plugin, () -> {
                    p.closeInventory();
                    buy(p, c.offer, c.times);
                });
            } else if (s == 23) {
                Bukkit.getScheduler().runTask(plugin, () -> reopen(p, c.back));
            }
            return;
        }
        if (!(e.getInventory().getHolder() instanceof Holder h)) {
            return;
        }
        e.setCancelled(true);
        int s = e.getRawSlot();
        String cat = h.catSlots.get(s);
        if (cat != null) {
            if (!cat.equals(h.category) || h.search != null) {
                Bukkit.getScheduler().runTask(plugin, () -> open(p, cat, null, 0));
            }
            return;
        }
        String sub = h.subSlots.get(s);
        if (sub != null) {
            if (!sub.equals(h.sub)) {
                Bukkit.getScheduler().runTask(plugin, () -> open(p, h.category, sub, 0));
            }
            return;
        }
        switch (s) {
            case S_PREV, S_NEXT -> {
                if (e.getCurrentItem() != null && e.getCurrentItem().getType() == Material.ARROW) {
                    int np = h.page + (s == S_PREV ? -1 : 1);
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (h.search != null) {
                            openSearch(p, h.search, np);
                        } else {
                            open(p, h.category, h.sub, np);
                        }
                    });
                }
                return;
            }
            case S_SEARCH, 13 -> {
                if (s == 13 && h.search == null) {
                    break;
                }
                Bukkit.getScheduler().runTask(plugin, () -> {
                    p.closeInventory();
                    plugin.prompt().askSearch(p);
                });
                return;
            }
            case S_PRICES -> {
                Bukkit.getScheduler().runTask(plugin, () -> plugin.recycleGui().openPrices(p, null));
                return;
            }
            case S_SELL -> {
                Bukkit.getScheduler().runTask(plugin, () -> plugin.recycleGui().openSell(p));
                return;
            }
            case S_MENU -> {
                Bukkit.getScheduler().runTask(plugin, () -> {
                    p.closeInventory();
                    String cmd = plugin.getConfig().getString("gui.menu-command", "caidan");
                    if (cmd != null && !cmd.isBlank()) {
                        p.performCommand(cmd);
                    }
                });
                return;
            }
            default -> {
            }
        }
        Offer o = h.offers.get(s);
        if (o == null) {
            return;
        }
        String why = lockedReason(o);
        if (why != null) {
            plugin.send(p, "&c[商店] " + why);
            return;
        }
        int times = e.isShiftClick() && maxTimes(o) >= 64 && o.kind() == Kind.ITEM ? Math.max(1, 64 / Math.max(1, o.amount())) : 1;
        Bukkit.getScheduler().runTask(plugin, () -> openConfirm(p, o, h, times));
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof Holder || e.getInventory().getHolder() instanceof ConfirmHolder) {
            e.setCancelled(true);
        }
    }

    Offer find(String id) {
        for (Category c : categories.values()) {
            for (Offer o : c.offers()) {
                if (o.id().equalsIgnoreCase(id)) {
                    return o;
                }
            }
        }
        return null;
    }

    List<String> categoryIds() {
        return new ArrayList<>(categories.keySet());
    }

    List<String> offerIds() {
        List<String> out = new ArrayList<>();
        for (Category c : categories.values()) {
            for (Offer o : c.offers()) {
                out.add(o.id());
            }
        }
        return out;
    }

    /** 指令里直接带份数时直接买（不问）。 */
    void buyDirect(Player p, String id, int times) {
        Offer o = find(id);
        if (o == null) {
            plugin.send(p, "&c[商店] 没有这个商品：" + id);
            return;
        }
        buy(p, o, Math.max(1, Math.min(maxTimes(o), times)));
    }

    void buy(Player p, Offer o, int times) {
        if (lockedReason(o) != null) {
            plugin.send(p, "&c[商店] " + lockedReason(o));
            return;
        }
        double cost = cost(p, o, times);
        double fee = Math.max(0, Math.round((cost - o.price() * times) * 100) / 100.0);
        if (!plugin.economy().has(p, cost)) {
            plugin.send(p, Text.fill(plugin.getConfig().getString("messages.no-money", "&c金币不够，需要 {cost}"),
                    "{cost}", Catalog.fmt(cost)));
            return;
        }
        if ((o.kind() == Kind.ITEM || o.kind() == Kind.SPAWNER) && !fits(p, o, times)) {
            plugin.msg(p, "inventory-full");
            return;
        }
        if (timed(o.kind()) && !plugin.perks().canAdd(p, o)) {
            plugin.msg(p, "perk-max");
            return;
        }
        if (!plugin.economy().withdraw(p, cost)) {
            plugin.msg(p, "pay-failed");
            return;
        }
        switch (o.kind()) {
            case ITEM -> {
                for (int i = 0; i < times; i++) {
                    give(p, stackOf(o, o.amount()));
                }
            }
            case SPAWNER -> give(p, spawner(o));
            case HASTE, XPBOOST, FLY -> plugin.perks().add(p, o);
        }
        plugin.send(p, Text.fill(plugin.getConfig().getString("messages.bought", "&a[商店] 购买成功，花费 {cost} 金币"),
                "{cost}", Catalog.fmt(cost)));
        if (fee > 0) {
            plugin.send(p, Text.fill(plugin.getConfig().getString("messages.buy-fee", " &7其中手续费 {fee} 金币"),
                    "{fee}", Catalog.fmt(fee)));
        }
        plugin.store().logSpend(p.getUniqueId(), p.getName(), "shop", o.id(), times, cost, fee).exceptionally(err -> {
            plugin.store().db().logError("写购买记录", err);
            return null;
        });
    }

    private static boolean fits(Player p, Offer o, int times) {
        int need = o.kind() == Kind.SPAWNER ? 1 : o.amount() * times;
        int max = o.material().getMaxStackSize();
        int free = 0;
        for (ItemStack it : p.getInventory().getStorageContents()) {
            if (it == null || it.getType().isAir()) {
                free += max;
            } else if (it.getType() == o.material() && o.kind() == Kind.ITEM && it.isSimilar(stackOf(o, 1))) {
                free += max - it.getAmount();
            }
            if (free >= need) {
                return true;
            }
        }
        return free >= need;
    }

    private static void give(Player p, ItemStack it) {
        for (ItemStack l : p.getInventory().addItem(it).values()) {
            p.getWorld().dropItemNaturally(p.getLocation(), l);
        }
    }

    static ItemStack spawner(Offer o) {
        ItemStack it = new ItemStack(Material.SPAWNER);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(Text.item(o.name() != null ? o.name() : "&e" + o.entity().name() + " 刷怪笼"));
        meta.lore(Text.lore(List.of("&7放下后自动变成对应的刷怪笼")));
        meta.getPersistentDataContainer().set(SPAWNER_KEY, PersistentDataType.STRING, o.entity().name());
        it.setItemMeta(meta);
        return it;
    }
}
