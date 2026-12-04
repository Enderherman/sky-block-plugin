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
        final List<String> catSlots = new ArrayList<>();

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
        title = Text.fill(title, "{fee}", Catalog.fmt(plugin.recycler().remoteFee() * 100));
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
                " &7- {name} ×{qty}{unit}：&e{value} &7（现价 {now}/{unit}{left}）");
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
            plugin.send(p, Text.fill(plugin.getConfig().getString("messages.sell-fee", " &7远程手续费 {fee} 金币（在主城卖免手续费）"),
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

    void openPrices(Player p, String category) {
        if (!plugin.recycler().loaded(p.getUniqueId())) {
            plugin.msg(p, "loading");
            return;
        }
        Catalog cat = plugin.recycler().catalog();
        PriceHolder h = new PriceHolder();
        h.category = category;
        h.inv = Bukkit.createInventory(h, 54, Text.color(plugin.getConfig().getString("gui.price-title", "&8回收价目表")));
        // 第一行：分类
        int slot = 0;
        for (Catalog.Category c : cat.categories()) {
            if (slot >= 9) {
                break;
            }
            boolean sel = c.id().equals(category);
            h.inv.setItem(slot, icon(c.icon(), (sel ? "&e&l" : "&f") + plain(c.name()),
                    List.of(sel ? "&a正在查看" : "&7点击查看")));
            h.catSlots.add(c.id());
            slot++;
        }
        if (category == null && !h.catSlots.isEmpty()) {
            category = h.catSlots.getFirst();
            h.category = category;
        }
        int i = 9;
        for (Catalog.Group g : cat.groupsIn(category)) {
            if (i >= 54) {
                break;
            }
            h.inv.setItem(i++, groupIcon(p, g));
        }
        p.openInventory(h.inv);
    }

    private static String plain(String s) {
        return s.replaceAll("&[0-9a-fk-orA-FK-OR]", "");
    }

    private ItemStack groupIcon(Player p, Catalog.Group g) {
        Recycler r = plugin.recycler();
        List<String> lore = new ArrayList<>();
        String u = g.unitName();
        lore.add("&7基础价：&f" + Catalog.fmt(g.price) + " &7/" + u);
        double now = r.unitPriceNow(p.getUniqueId(), g);
        lore.add("&7你现在卖：&e" + Catalog.fmt(Math.round(now * 100) / 100.0) + " &7/" + u);
        double left = r.fullLeftUnits(p.getUniqueId(), g);
        if (left < 0) {
            lore.add("&7不递减");
        } else {
            lore.add("&7满价额度：&f" + Catalog.fmt(g.quotaUnits) + u + " &7/天，还剩 &f" + Catalog.fmt(Math.floor(left * 10) / 10) + u);
        }
        double dyn = r.dynamicOf(g);
        if (Math.abs(dyn - 1) > 0.005) {
            lore.add((dyn > 1 ? "&a" : "&c") + "全服行情 ×" + String.format("%.2f", dyn));
        }
        if (r.paused().contains(g.id)) {
            lore.add("&c暂停回收中");
        }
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
        if (s >= 0 && s < h.catSlots.size()) {
            String c = h.catSlots.get(s);
            if (!c.equals(h.category)) {
                Bukkit.getScheduler().runTask(plugin, () -> openPrices(p, c));
            }
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof PriceHolder) {
            e.setCancelled(true);
        }
    }
}
