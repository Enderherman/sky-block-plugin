package pw.mc1800.sg.shop;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 回收箱（放进去、关掉就卖）和价目表。 */
final class RecycleGui implements Listener {

    private final ShopPlugin plugin;

    RecycleGui(ShopPlugin plugin) {
        this.plugin = plugin;
    }

    private static final class SellHolder implements InventoryHolder {
        Inventory inv;
        boolean remote;

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    private static final class PriceHolder implements InventoryHolder {
        Inventory inv;
        String category;
        int page;
        final List<String> catSlots = new ArrayList<>();
        final Map<Integer, String> groups = new java.util.HashMap<>();

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    boolean isRemote(Player p) {
        return !plugin.settings().freeWorlds.contains(p.getWorld().getName());
    }

    // ---------- 回收箱 ----------

    void openSell(Player p) {
        if (!plugin.recycler().loaded(p.getUniqueId())) {
            plugin.msg(p, "loading");
            return;
        }
        SellHolder h = new SellHolder();
        h.remote = isRemote(p);
        String title = plugin.getConfig().getString(h.remote ? "gui.sell-title-remote" : "gui.sell-title",
                h.remote ? "&8回收箱 &c(远程，手续费 {fee}%)" : "&8回收箱 &7(放入后关闭即出售)");
        title = Text.fill(title, "{fee}", Catalog.fmt(plugin.recycler().remoteFee(p) * 100));
        h.inv = Bukkit.createInventory(h, 54, Text.color(title));
        p.openInventory(h.inv);
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (!(e.getInventory().getHolder() instanceof SellHolder h) || !(e.getPlayer() instanceof Player p)) {
            return;
        }
        List<ItemStack> items = new ArrayList<>();
        for (ItemStack it : h.inv.getContents()) {
            if (it != null && !it.getType().isAir()) {
                items.add(it.clone());
            }
        }
        h.inv.clear();
        if (items.isEmpty()) {
            return;
        }
        report(p, plugin.recycler().sell(p, items, h.remote));
    }

    /** 插件停用时关闭事件不会再派给我们，箱子里还没卖的先还给玩家。 */
    static void returnItems(Player p) {
        if (!(p.getOpenInventory().getTopInventory().getHolder() instanceof SellHolder h)) {
            return;
        }
        List<ItemStack> items = new ArrayList<>();
        for (ItemStack it : h.inv.getContents()) {
            if (it != null && !it.getType().isAir()) {
                items.add(it.clone());
            }
        }
        h.inv.clear();
        giveBack(p, items);
    }

    /** 退回不收的东西并在聊天框列出卖了多少。 */
    void report(Player p, Recycler.Sale s) {
        giveBack(p, s.rejected());
        if (s.error() != null) {
            plugin.msg(p, "sell-error-" + s.error());
            return;
        }
        if (s.lines().isEmpty()) {
            plugin.msg(p, "sell-nothing");
            return;
        }
        plugin.send(p, Text.fill(plugin.getConfig().getString("messages.sell-header", "&a[回收] &f共得 &e{money} &f金币"),
                "{money}", String.valueOf(s.payout())));
        String line = plugin.getConfig().getString("messages.sell-line",
                " &f- {name} ×{qty}{unit}：&e{value} &f（现价 {now}/{unit}{left}）");
        for (Recycler.Line l : s.lines()) {
            Catalog.Group g = l.group();
            double left = plugin.recycler().fullLeftUnits(p.getUniqueId(), g);
            String leftText = left < 0 ? "" : left > 0
                    ? Text.fill(plugin.getConfig().getString("messages.left-full", "，满价还剩 {left}{unit}"), "{left}", Catalog.fmt(Math.floor(left * 10) / 10), "{unit}", g.unitName())
                    : plugin.getConfig().getString("messages.left-none", "，已过满价额度");
            plugin.send(p, Text.fill(line, "{name}", g.name, "{qty}", Catalog.fmt(Math.round(l.qty() / g.unit * 10) / 10.0),
                    "{unit}", g.unitName(), "{value}", Catalog.fmt(Math.round(l.value() * 10) / 10.0),
                    "{now}", Catalog.fmt(Math.round(plugin.recycler().unitPriceNow(p.getUniqueId(), g) * 100) / 100.0),
                    "{left}", leftText));
        }
        if (s.fee() > 0) {
            plugin.send(p, Text.fill(plugin.getConfig().getString("messages.sell-fee", " &f远程手续费 {fee} 金币（在主城卖免手续费）"),
                    "{fee}", Catalog.fmt(Math.round(s.fee() * 10) / 10.0)));
        }
        if (!s.rejected().isEmpty()) {
            plugin.msg(p, "sell-returned");
        }
    }

    private static void giveBack(Player p, List<ItemStack> items) {
        for (ItemStack it : items) {
            Map<Integer, ItemStack> left = p.getInventory().addItem(it);
            for (ItemStack l : left.values()) {
                p.getWorld().dropItemNaturally(p.getLocation(), l);
            }
        }
    }

    // ---------- 价目表 ----------
    // 和 /sd 同一套布局：第 1 行分类（居中），第 2 行指示条，第 3~5 行回收项（每页 27 个），
    // 第 6 行翻页、回收箱入口、余额、系统商店入口。点回收项 = 聊天框输入数量出售。

    private static final int PAGE = 27;

    void openPrices(Player p, String category) {
        openPrices(p, category, 0);
    }

    void openPrices(Player p, String category, int page) {
        if (!plugin.recycler().loaded(p.getUniqueId())) {
            plugin.msg(p, "loading");
            return;
        }
        Catalog cat = plugin.recycler().catalog();
        List<Catalog.Category> cats = new ArrayList<>(cat.categories());
        final String want = category;
        if (cats.stream().noneMatch(c -> c.id().equals(want)) && !cats.isEmpty()) {
            category = cats.getFirst().id();
        }
        String curId = category;
        Catalog.Category cur = cats.stream().filter(c -> c.id().equals(curId)).findFirst().orElse(null);
        String catName = cur == null ? "" : plain(cur.name());
        PriceHolder h = new PriceHolder();
        h.category = category;
        h.inv = Bukkit.createInventory(h, 54, Text.color(Text.fill(
                plugin.getConfig().getString("gui.price-title", "&8回收价目表 &7» &0{category}"), "{category}", catName)));
        for (int i = 0; i < 9; i++) {
            h.catSlots.add(null);
        }
        int n = Math.min(9, cats.size());
        int start = (9 - n) / 2;
        for (int i = 0; i < n; i++) {
            Catalog.Category c = cats.get(i);
            boolean sel = c.id().equals(category);
            int count = cat.groupsIn(c.id()).size();
            ItemStack it = icon(c.icon(), (sel ? "&e&l» " : "&f") + plain(c.name()) + (sel ? " &e&l«" : ""),
                    List.of("&f共 " + count + " 种回收物", sel ? "&a▶ 正在查看" : "&e▶ 点击切换"));
            if (sel) {
                glow(it);
            }
            h.inv.setItem(start + i, it);
            h.catSlots.set(start + i, c.id());
            h.inv.setItem(9 + start + i, icon(sel ? Material.LIME_STAINED_GLASS_PANE : Material.GRAY_STAINED_GLASS_PANE,
                    sel ? "&a▲ " + plain(c.name()) : " ", List.of()));
        }
        for (int i = 9; i < 18; i++) {
            if (h.inv.getItem(i) == null) {
                h.inv.setItem(i, icon(Material.GRAY_STAINED_GLASS_PANE, " ", List.of()));
            }
        }
        List<Catalog.Group> list = new ArrayList<>(cat.groupsIn(category));
        int pages = Math.max(1, (list.size() + PAGE - 1) / PAGE);
        h.page = Math.max(0, Math.min(page, pages - 1));
        for (int i = 0; i < PAGE; i++) {
            int idx = h.page * PAGE + i;
            if (idx >= list.size()) {
                break;
            }
            Catalog.Group g = list.get(idx);
            h.inv.setItem(18 + i, groupIcon(p, g, catName));
            h.groups.put(18 + i, g.id);
        }
        for (int i = 45; i < 54; i++) {
            h.inv.setItem(i, icon(Material.BLACK_STAINED_GLASS_PANE, " ", List.of()));
        }
        if (h.page > 0) {
            h.inv.setItem(45, icon(Material.ARROW, "&e◀ 上一页", List.of("&f第 " + h.page + "/" + pages + " 页")));
        }
        if (h.page < pages - 1) {
            h.inv.setItem(53, icon(Material.ARROW, "&e下一页 ▶", List.of("&f第 " + (h.page + 2) + "/" + pages + " 页")));
        }
        boolean remote = isRemote(p);
        h.inv.setItem(47, icon(Material.HOPPER, "&a&l打开回收箱", List.of("&f把东西放进去，关掉就一起卖掉",
                remote ? "&c不在主城：远程手续费 " + Catalog.fmt(plugin.recycler().remoteFee(p) * 100) + "%" : "&a在主城卖免手续费",
                "", "&e▶ 点击打开")));
        h.inv.setItem(49, icon(Material.GOLD_INGOT, "&6你的余额",
                List.of("&e" + Catalog.fmt(Math.floor(plugin.economy().balance(p))) + " &f金币", "",
                        "&f点回收物，在聊天框输入数量出售", "&f回收价固定，不限量")));
        h.inv.setItem(51, icon(Material.EMERALD, "&b&l系统商店", List.of("&f买东西去这里", "", "&e▶ 点击打开 &f(/sd)")));
        p.openInventory(h.inv);
    }

    private static String plain(String s) {
        return s == null ? "" : s.replaceAll("&[0-9a-fk-orA-FK-OR]", "");
    }

    private static void glow(ItemStack it) {
        ItemMeta meta = it.getItemMeta();
        meta.setEnchantmentGlintOverride(true);
        it.setItemMeta(meta);
    }

    private ItemStack groupIcon(Player p, Catalog.Group g, String catName) {
        Recycler r = plugin.recycler();
        List<String> lore = new ArrayList<>();
        lore.add("&3" + catName);
        lore.add("");
        String u = g.unitName();
        lore.add("&f基础价：&f" + Catalog.fmt(g.price) + " &f/" + u);
        double left = r.fullLeftUnits(p.getUniqueId(), g);
        if (left >= 0) {
            lore.add("&f满价额度：&f" + Catalog.fmt(g.quotaUnits) + u + " &f/天，还剩 &f" + Catalog.fmt(Math.floor(left * 10) / 10) + u);
        }
        double dyn = r.dynamicOf(g);
        if (Math.abs(dyn - 1) > 0.005) {
            lore.add((dyn > 1 ? "&a" : "&c") + "全服行情 ×" + String.format("%.2f", dyn));
        }
        lore.add("");
        lore.add(r.paused().contains(g.id) ? "&c✖ 暂停回收中" : "&a▶ 点击输入数量出售");
        return icon(g.icon, "&f" + g.name, lore);
    }

    static ItemStack icon(Material m, String name, List<String> lore) {
        ItemStack it = new ItemStack(m == null || !m.isItem() ? Material.PAPER : m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(Text.item(name));
        meta.lore(Text.lore(lore));
        meta.addItemFlags(ItemFlag.values());
        it.setItemMeta(meta);
        return it;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof PriceHolder h) || !(e.getWhoClicked() instanceof Player p)) {
            return;
        }
        e.setCancelled(true);
        int s = e.getRawSlot();
        if (s >= 0 && s < 9) {
            String c = h.catSlots.get(s);
            if (c != null && !c.equals(h.category)) {
                Bukkit.getScheduler().runTask(plugin, () -> openPrices(p, c, 0));
            }
            return;
        }
        switch (s) {
            case 45, 53 -> {
                if (e.getCurrentItem() != null && e.getCurrentItem().getType() == Material.ARROW) {
                    int np = h.page + (s == 45 ? -1 : 1);
                    Bukkit.getScheduler().runTask(plugin, () -> openPrices(p, h.category, np));
                }
                return;
            }
            case 47 -> {
                Bukkit.getScheduler().runTask(plugin, () -> openSell(p));
                return;
            }
            case 51 -> {
                Bukkit.getScheduler().runTask(plugin, () -> plugin.shopMenu().open(p, null));
                return;
            }
            default -> {
            }
        }
        String gid = h.groups.get(s);
        if (gid != null) {
            Bukkit.getScheduler().runTask(plugin, () -> {
                p.closeInventory();
                plugin.prompt().askSell(p, gid);
            });
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof PriceHolder) {
            e.setCancelled(true);
        }
    }
}
