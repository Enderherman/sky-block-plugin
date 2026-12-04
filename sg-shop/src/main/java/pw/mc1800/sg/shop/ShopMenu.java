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
                 EntityType entity, int minutes, int maxMinutes, int openDay, boolean bulk) {
    }

    record Category(String id, String name, Material icon, List<Offer> offers) {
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
            List<Offer> offers = new ArrayList<>();
            for (Map<?, ?> m : s.getMapList("items")) {
                try {
                    offers.add(parse(m));
                } catch (RuntimeException e) {
                    log.warning("shop.yml " + id + "：有一项写错了（" + e.getMessage() + "），已跳过：" + m);
                }
            }
            Material icon = Material.matchMaterial(s.getString("icon", "CHEST"));
            categories.put(id, new Category(id, s.getString("name", id), icon == null ? Material.CHEST : icon, offers));
        }
    }

    private static Offer parse(Map<?, ?> m) {
        String id = str(m, "id", null);
        if (id == null) {
            throw new IllegalArgumentException("缺 id");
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
                Boolean.parseBoolean(str(m, "bulk", kind == Kind.ITEM ? "true" : "false")));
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
    // 主界面 54 格：第 1 行分类，第 2 行指示条（当前分类下方亮绿），第 3~5 行商品（每页 27 个），第 6 行翻页和余额。
    // 点商品进确认界面：加减份数，点「确认购买」才扣钱。

    private static final int PAGE = 27;

    private static final class Holder implements InventoryHolder {
        Inventory inv;
        String category;
        int page;
        final List<String> catSlots = new ArrayList<>();
        final Map<Integer, Offer> offers = new LinkedHashMap<>();

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    private static final class ConfirmHolder implements InventoryHolder {
        Inventory inv;
        Offer offer;
        String category;
        int page;
        int times = 1;

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    void open(Player p, String category) {
        open(p, category, 0);
    }

    void open(Player p, String category, int page) {
        Holder h = new Holder();
        if ((category == null || !categories.containsKey(category)) && !categories.isEmpty()) {
            category = categories.keySet().iterator().next();
        }
        h.category = category;
        Category cur = categories.get(category);
        String catName = cur == null ? "" : plain(cur.name());
        h.inv = Bukkit.createInventory(h, 54, Text.color(Text.fill(
                plugin.getConfig().getString("gui.shop-title", "&8系统商店 &7» &0{category}"), "{category}", catName)));
        // 第 1 行分类，居中排列
        List<Category> cats = new ArrayList<>(categories.values());
        int n = Math.min(9, cats.size());
        int start = (9 - n) / 2;
        for (int i = 0; i < 9; i++) {
            h.catSlots.add(null);
        }
        for (int i = 0; i < n; i++) {
            Category c = cats.get(i);
            boolean sel = c.id().equals(category);
            ItemStack it = RecycleGui.icon(c.icon(), (sel ? "&e&l» " : "&f") + plain(c.name()) + (sel ? " &e&l«" : ""),
                    List.of("&7共 " + c.offers().size() + " 件商品", sel ? "&a▶ 正在查看" : "&e▶ 点击切换"));
            if (sel) {
                glow(it);
            }
            h.inv.setItem(start + i, it);
            h.catSlots.set(start + i, c.id());
            h.inv.setItem(9 + start + i, pane(sel ? Material.LIME_STAINED_GLASS_PANE : Material.GRAY_STAINED_GLASS_PANE,
                    sel ? "&a▲ " + plain(c.name()) : " "));
        }
        for (int i = 9; i < 18; i++) {
            if (h.inv.getItem(i) == null) {
                h.inv.setItem(i, pane(Material.GRAY_STAINED_GLASS_PANE, " "));
            }
        }
        List<Offer> list = cur == null ? List.of() : cur.offers();
        int pages = Math.max(1, (list.size() + PAGE - 1) / PAGE);
        h.page = Math.max(0, Math.min(page, pages - 1));
        for (int i = 0; i < PAGE; i++) {
            int idx = h.page * PAGE + i;
            if (idx >= list.size()) {
                break;
            }
            Offer o = list.get(idx);
            h.inv.setItem(18 + i, display(o, catName));
            h.offers.put(18 + i, o);
        }
        for (int i = 45; i < 54; i++) {
            h.inv.setItem(i, pane(Material.BLACK_STAINED_GLASS_PANE, " "));
        }
        if (h.page > 0) {
            h.inv.setItem(45, RecycleGui.icon(Material.ARROW, "&e◀ 上一页", List.of("&7第 " + h.page + "/" + pages + " 页")));
        }
        if (h.page < pages - 1) {
            h.inv.setItem(53, RecycleGui.icon(Material.ARROW, "&e下一页 ▶", List.of("&7第 " + (h.page + 2) + "/" + pages + " 页")));
        }
        h.inv.setItem(49, RecycleGui.icon(Material.GOLD_INGOT, "&6你的余额",
                List.of("&e" + Catalog.fmt(Math.floor(plugin.economy().balance(p))) + " &7金币", "",
                        "&7点商品选择数量，确认后才扣钱", "&7回收物品请用 &f/hs")));
        h.inv.setItem(51, RecycleGui.icon(Material.HOPPER, "&a&l回收价目表", List.of("&7看看什么东西能卖给系统", "", "&e▶ 点击打开 &7(/hs list)")));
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

    /** 「 · 16 个 20 金币/份」这样的单价说明。 */
    String perUnit(Offer o) {
        String each = o.kind() == Kind.ITEM && o.amount() > 1 ? o.amount() + " 个 " : "";
        String suffix = timed(o.kind()) ? "（+" + o.minutes() + " 分钟）" : "";
        return " &7· " + (each.isEmpty() ? "" : "每份 " + each) + "&e" + Catalog.fmt(o.price()) + " &7金币" + suffix;
    }

    /** 一次最多买几份。 */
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

    private ItemStack display(Offer o, String catName) {
        List<String> lore = new ArrayList<>();
        lore.add("&8" + catName);
        lore.addAll(o.lore());
        lore.add("");
        if (o.kind() == Kind.ITEM && o.amount() > 1) {
            lore.add("&7每份：&f" + o.amount() + " 个");
        }
        lore.add("&7价格：&e" + Catalog.fmt(o.price()) + " &7金币" + (o.kind() == Kind.ITEM && o.amount() > 1 ? "/份" : ""));
        switch (o.kind()) {
            case HASTE, XPBOOST, FLY -> lore.add("&7每次 +" + o.minutes() + " 分钟，最多叠到 " + o.maxMinutes() + " 分钟");
            default -> {
            }
        }
        lore.add("");
        String why = lockedReason(o);
        lore.add(why != null ? "&c✖ " + why : "&a▶ 点击选择数量购买");
        ItemStack it = RecycleGui.icon(o.material(), nameOf(o), lore);
        it.setAmount(Math.max(1, Math.min(64, o.kind() == Kind.ITEM ? o.amount() : 1)));
        return it;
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

    private void openConfirm(Player p, Offer o, String category, int page, int times) {
        ConfirmHolder h = new ConfirmHolder();
        h.offer = o;
        h.category = category;
        h.page = page;
        h.times = Math.max(1, Math.min(maxTimes(o), times));
        h.inv = Bukkit.createInventory(h, 27, Text.color(plugin.getConfig().getString("gui.confirm-title", "&8确认购买")));
        for (int i = 0; i < 27; i++) {
            h.inv.setItem(i, pane(Material.GRAY_STAINED_GLASS_PANE, " "));
        }
        double cost = o.price() * h.times;
        double bal = plugin.economy().balance(p);
        List<String> lore = new ArrayList<>();
        lore.add("&7购买：&f" + h.times + " 份" + (o.kind() == Kind.ITEM && o.amount() > 1 ? "（共 " + o.amount() * h.times + " 个）" : ""));
        lore.add("&7合计：&e" + Catalog.fmt(cost) + " &7金币");
        lore.add("&7余额：" + (bal >= cost ? "&a" : "&c") + Catalog.fmt(Math.floor(bal)) + " &7金币");
        ItemStack show = RecycleGui.icon(o.material(), nameOf(o), lore);
        show.setAmount(Math.max(1, Math.min(64, h.times)));
        h.inv.setItem(4, show);
        if (maxTimes(o) > 1) {
            int[] deltas = {-16, -8, -1, 1, 8, 16};
            int[] slots = {10, 11, 12, 14, 15, 16};
            for (int i = 0; i < deltas.length; i++) {
                int d = deltas[i];
                ItemStack b = RecycleGui.icon(d < 0 ? Material.RED_STAINED_GLASS_PANE : Material.LIME_STAINED_GLASS_PANE,
                        (d < 0 ? "&c" : "&a+") + d + " 份", List.of("&7当前 " + h.times + " 份，最多 " + maxTimes(o) + " 份"));
                b.setAmount(Math.abs(d));
                h.inv.setItem(slots[i], b);
            }
        }
        h.inv.setItem(13, RecycleGui.icon(Material.PAPER, "&f数量：&e" + h.times + " 份",
                List.of("&7合计 &e" + Catalog.fmt(cost) + " &7金币")));
        h.inv.setItem(21, RecycleGui.icon(Material.LIME_CONCRETE, "&a&l✔ 确认购买",
                List.of("&7" + h.times + " 份，共 &e" + Catalog.fmt(cost) + " &7金币")));
        h.inv.setItem(23, RecycleGui.icon(Material.RED_CONCRETE, "&c&l✖ 返回", List.of("&7不买了，回到商品列表")));
        p.openInventory(h.inv);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) {
            return;
        }
        if (e.getInventory().getHolder() instanceof ConfirmHolder c) {
            e.setCancelled(true);
            int s = e.getRawSlot();
            int[] deltas = {-16, -8, -1, 1, 8, 16};
            int[] slots = {10, 11, 12, 14, 15, 16};
            for (int i = 0; i < slots.length; i++) {
                if (s == slots[i] && maxTimes(c.offer) > 1) {
                    int t = c.times + deltas[i];
                    Bukkit.getScheduler().runTask(plugin, () -> openConfirm(p, c.offer, c.category, c.page, t));
                    return;
                }
            }
            if (s == 21) {
                Bukkit.getScheduler().runTask(plugin, () -> {
                    p.closeInventory();
                    buy(p, c.offer, c.times);
                });
            } else if (s == 23) {
                Bukkit.getScheduler().runTask(plugin, () -> open(p, c.category, c.page));
            }
            return;
        }
        if (!(e.getInventory().getHolder() instanceof Holder h)) {
            return;
        }
        e.setCancelled(true);
        int s = e.getRawSlot();
        if (s >= 0 && s < 9) {
            String c = h.catSlots.get(s);
            if (c != null && !c.equals(h.category)) {
                Bukkit.getScheduler().runTask(plugin, () -> open(p, c, 0));
            }
            return;
        }
        if (s == 51) {
            Bukkit.getScheduler().runTask(plugin, () -> plugin.recycleGui().openPrices(p, null));
            return;
        }
        if (s == 45 || s == 53) {
            int np = h.page + (s == 45 ? -1 : 1);
            Bukkit.getScheduler().runTask(plugin, () -> open(p, h.category, np));
            return;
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
        Bukkit.getScheduler().runTask(plugin, () -> openConfirm(p, o, h.category, h.page, 1));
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
        double cost = o.price() * times;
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
                    give(p, new ItemStack(o.material(), o.amount()));
                }
            }
            case SPAWNER -> give(p, spawner(o));
            case HASTE, XPBOOST, FLY -> plugin.perks().add(p, o);
        }
        plugin.send(p, Text.fill(plugin.getConfig().getString("messages.bought", "&a[商店] 购买成功，花费 {cost} 金币"),
                "{cost}", Catalog.fmt(cost)));
        plugin.store().logSpend(p.getUniqueId(), p.getName(), "shop", o.id(), times, cost).exceptionally(err -> {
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
            } else if (it.getType() == o.material() && o.kind() == Kind.ITEM && it.isSimilar(new ItemStack(o.material()))) {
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
