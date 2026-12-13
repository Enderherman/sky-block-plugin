package pw.mc1800.sg.qiugou;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 求购市场界面：上 5 行求购，最下一行翻页/我的/说明/领货。 */
final class Gui implements InventoryHolder {
    private static final int PER_PAGE = 45;

    final QiugouPlugin plugin;
    final int page;
    final boolean mine;
    final Map<Integer, String> slots = new HashMap<>();
    private Inventory inv;

    private Gui(QiugouPlugin plugin, int page, boolean mine) {
        this.plugin = plugin;
        this.page = page;
        this.mine = mine;
    }

    @Override
    public Inventory getInventory() {
        return inv;
    }

    static void open(QiugouPlugin plugin, Player p, int page, boolean mine) {
        List<Order> list = new ArrayList<>(plugin.store.all());
        if (mine) {
            list.removeIf(o -> !o.buyer.equals(p.getUniqueId()));
        }
        list.sort(Comparator.comparingLong((Order o) -> o.created).reversed());
        int pages = Math.max(1, (list.size() + PER_PAGE - 1) / PER_PAGE);
        page = Math.max(0, Math.min(page, pages - 1));
        Gui g = new Gui(plugin, page, mine);
        String title = plugin.title + (mine ? " · 我的" : "") + " (" + (page + 1) + "/" + pages + ")";
        g.inv = Bukkit.createInventory(g, 54, QiugouPlugin.MM.deserialize(title));
        int from = page * PER_PAGE;
        for (int i = 0; i < PER_PAGE && from + i < list.size(); i++) {
            Order o = list.get(from + i);
            g.inv.setItem(i, icon(plugin, p, o));
            g.slots.put(i, o.id);
        }
        if (page > 0) {
            g.inv.setItem(45, button(Material.ARROW, "<yellow>上一页"));
        }
        g.inv.setItem(47, mine ? button(Material.CHEST, "<yellow>返回全部求购")
                : button(Material.WRITABLE_BOOK, "<yellow>我的求购", "<gray>查看、取消自己发布的求购"));
        g.inv.setItem(49, button(Material.OAK_SIGN, "<gold>怎么发布求购",
                "<gray>1. 手持你想收的物品",
                "<gray>2. 输入 <white>/qg fabu <单价> <数量>",
                "<gray>   例如 <white>/qg fabu 3 640",
                "",
                "<gray>发布时预扣全部货款，另收发布费 <white>" + Money.fmt(plugin.fee),
                "<gray>有人交货时，对方拿到货款并扣 <white>" + Math.round(plugin.tax * 100) + "%</white> 手续费",
                "<gray>取消或到期退还剩余货款，发布费不退"));
        int mail = plugin.store.mailCount(p.getUniqueId());
        g.inv.setItem(51, button(mail > 0 ? Material.ENDER_CHEST : Material.BARREL,
                "<green>领取收购到的货" + (mail > 0 ? " <white>(" + mail + ")" : ""),
                mail > 0 ? "<gray>点击放进背包" : "<gray>暂时没有"));
        if (page < pages - 1) {
            g.inv.setItem(53, button(Material.ARROW, "<yellow>下一页"));
        }
        p.openInventory(g.inv);
    }

    private static Component line(String mini) {
        return QiugouPlugin.MM.deserialize(mini).decoration(TextDecoration.ITALIC, false);
    }

    private static ItemStack button(Material m, String name, String... lore) {
        ItemStack s = new ItemStack(m);
        ItemMeta meta = s.getItemMeta();
        meta.displayName(line(name));
        List<Component> l = new ArrayList<>();
        for (String x : lore) {
            l.add(line(x));
        }
        meta.lore(l);
        s.setItemMeta(meta);
        return s;
    }

    private static ItemStack icon(QiugouPlugin plugin, Player viewer, Order o) {
        ItemStack s = o.template.clone();
        s.setAmount(Math.max(1, Math.min(o.remaining, s.getMaxStackSize())));
        ItemMeta meta = s.getItemMeta();
        List<Component> l = new ArrayList<>();
        List<Component> old = meta.lore();
        if (old != null) {
            l.addAll(old);
            l.add(Component.empty());
        }
        double net = Money.round(o.price * (1 - plugin.tax));
        l.add(line("<dark_gray>――――――――――――"));
        l.add(line("<gray>收购人：<white>" + o.buyerName));
        l.add(line("<gray>单价：<gold>" + Money.fmt(o.price) + "</gold> <dark_gray>(到手 " + Money.fmt(net) + ")"));
        l.add(line("<gray>还收：<white>" + o.remaining + "</white> / " + o.total));
        l.add(line("<gray>到期：<white>" + new SimpleDateFormat("MM-dd HH:mm").format(new Date(o.expires))));
        l.add(Component.empty());
        if (o.buyer.equals(viewer.getUniqueId())) {
            l.add(line("<aqua>这是你的求购"));
            l.add(line("<red>Shift + 右键 取消并退回剩余货款"));
        } else {
            int have = QiugouPlugin.countSimilar(viewer.getInventory(), o.template);
            l.add(line("<gray>你背包里有 <white>" + have + "</white> 个"));
            l.add(line("<green>左键 交一组 · 右键 交全部"));
        }
        meta.lore(l);
        s.setItemMeta(meta);
        return s;
    }

    static final class Listener implements org.bukkit.event.Listener {
        private final QiugouPlugin plugin;

        Listener(QiugouPlugin plugin) {
            this.plugin = plugin;
        }

        @EventHandler
        public void onDrag(InventoryDragEvent e) {
            if (e.getView().getTopInventory().getHolder() instanceof Gui) {
                e.setCancelled(true);
            }
        }

        @EventHandler
        public void onClick(InventoryClickEvent e) {
            if (!(e.getView().getTopInventory().getHolder() instanceof Gui g)) {
                return;
            }
            e.setCancelled(true);
            if (!(e.getWhoClicked() instanceof Player p)) {
                return;
            }
            int raw = e.getRawSlot();
            if (raw < 0 || raw >= 54) {
                return;
            }
            ClickType c = e.getClick();
            switch (raw) {
                case 45 -> { if (g.page > 0) reopen(p, g.page - 1, g.mine); return; }
                case 53 -> { reopen(p, g.page + 1, g.mine); return; }
                case 47 -> { reopen(p, 0, !g.mine); return; }
                case 49 -> { return; }
                case 51 -> { plugin.claim(p, false); reopen(p, g.page, g.mine); return; }
                default -> { }
            }
            String id = g.slots.get(raw);
            if (id == null) {
                return;
            }
            Order o = plugin.store.orders.get(id);
            if (o == null) {
                reopen(p, g.page, g.mine);
                return;
            }
            if (o.buyer.equals(p.getUniqueId())) {
                if (c == ClickType.SHIFT_RIGHT) {
                    plugin.cancel(p, id);
                    reopen(p, g.page, g.mine);
                }
                return;
            }
            if (c == ClickType.LEFT || c == ClickType.SHIFT_LEFT) {
                plugin.deliver(p, id, Math.max(1, o.template.getMaxStackSize()));
            } else if (c == ClickType.RIGHT || c == ClickType.SHIFT_RIGHT) {
                plugin.deliver(p, id, Integer.MAX_VALUE);
            } else {
                return;
            }
            reopen(p, g.page, g.mine);
        }

        private void reopen(Player p, int page, boolean mine) {
            Bukkit.getScheduler().runTask(plugin, () -> Gui.open(plugin, p, page, mine));
        }
    }
}
