package pw.mc1800.sg.board;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import pw.mc1800.sg.board.land.LandHook;

/** /ggl 菜单、选牌子、确认页、我的告示牌（B6）。 */
final class Menus implements Listener {

    enum Kind { MAIN, PICK, CONFIRM, MINE }

    static final class Holder implements InventoryHolder {
        final Kind kind;
        final int slot;
        final LandHook.Claim claim;
        Inventory inv;

        Holder(Kind kind, int slot, LandHook.Claim claim) {
            this.kind = kind;
            this.slot = slot;
            this.claim = claim;
        }

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    private final BoardPlugin plugin;
    private final Set<UUID> onlyOpen = new HashSet<>();

    Menus(BoardPlugin plugin) {
        this.plugin = plugin;
    }

    /** 第 no 块（1~24）在菜单里的格子：每行 6 块，从第 2 列开始。 */
    static int index(int no) {
        int r = (no - 1) / 6;
        int c = (no - 1) % 6;
        return r * 9 + 1 + c;
    }

    static int slotAt(int index) {
        int r = index / 9;
        int c = index % 9 - 1;
        if (r > 3 || c < 0 || c > 5) {
            return -1;
        }
        return r * 6 + c + 1;
    }

    private static ItemStack item(Material m, String name, NamedTextColor color, List<String> lore, boolean glint) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(Component.text(name, color).decoration(TextDecoration.ITALIC, false));
        List<Component> l = new ArrayList<>();
        for (String s : lore) {
            l.add(Component.text(s, NamedTextColor.WHITE).decoration(TextDecoration.ITALIC, false));
        }
        meta.lore(l);
        if (glint) {
            meta.addEnchant(Enchantment.UNBREAKING, 1, true);
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
        }
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        it.setItemMeta(meta);
        return it;
    }

    private ItemStack slotIcon(Player viewer, Slot s, boolean forPick) {
        String no = BoardPlugin.two(s.no);
        Settings c = plugin.settings();
        if (s.isEmpty()) {
            return item(forPick ? Material.LIME_STAINED_GLASS_PANE : Material.GRAY_STAINED_GLASS_PANE,
                    no + " 号 · 空位招租", forPick ? NamedTextColor.GREEN : NamedTextColor.GRAY,
                    List.of(Signs.fmt(c.price()) + " 金币 / " + c.days() + " 天",
                            forPick ? "点这里租下这块" : "到你的店门口输入 /ggl zu"), false);
        }
        boolean mine = viewer.getUniqueId().equals(s.owner);
        String title = s.hasText() ? s.line(0) : s.ownerName + " 的店";
        List<String> lore = new ArrayList<>();
        if (s.hasText()) {
            for (int i = 1; i < 4; i++) {
                if (!s.line(i).isBlank()) {
                    lore.add(s.line(i));
                }
            }
        }
        lore.add(plugin.signs().label(s));
        if (forPick) {
            return item(Material.RED_STAINED_GLASS_PANE, no + " 号 · " + title, NamedTextColor.RED, lore, false);
        }
        boolean bad = s.isGrace() || s.closed || s.warpBad != null;
        if (bad) {
            lore.add(s.isGrace() ? "已到期" : s.closed ? "打烊中" : "传送点失效");
            lore.add("右键详情");
            return item(Material.RED_STAINED_GLASS_PANE, no + " 号 · " + title, NamedTextColor.RED, lore, mine);
        }
        lore.add(plugin.teleports().whereDenied(viewer) == null ? "左键传送 · 右键详情" : "回主城才能传送 · 右键详情");
        if (mine) {
            lore.add("潜行左键改字");
        }
        return item(Material.OAK_SIGN, no + " 号 · " + title, NamedTextColor.GOLD, lore, mine);
    }

    void openMain(Player p) {
        Holder h = new Holder(Kind.MAIN, 0, null);
        Inventory inv = Bukkit.createInventory(h, 54, Component.text("公告栏 · 告示亭"));
        h.inv = inv;
        boolean only = onlyOpen.contains(p.getUniqueId());
        for (int no = 1; no <= 24; no++) {
            Slot s = plugin.slot(no);
            if (only && (s.isEmpty() || s.isGrace() || s.closed || s.warpBad != null)) {
                inv.setItem(index(no), item(Material.LIGHT_GRAY_STAINED_GLASS_PANE, BoardPlugin.two(no) + " 号",
                        NamedTextColor.DARK_GRAY, List.of(), false));
            } else {
                inv.setItem(index(no), slotIcon(p, s, false));
            }
        }
        inv.setItem(45, item(Material.WRITABLE_BOOK, "我的告示牌", NamedTextColor.AQUA,
                List.of("续租、改字、设传送点、打烊、退租"), false));
        inv.setItem(47, item(Material.BOOK, "怎么用", NamedTextColor.YELLOW, List.of(
                "1. 站在你的店门口（自己的地皮、公会地或领地）",
                "   领地店先 /res tpset 设好领地传送点",
                "2. 输入 /ggl zu 选一块，" + Signs.fmt(plugin.settings().price()) + " 金币 / "
                        + plugin.settings().days() + " 天",
                "3. 潜行右键自己的牌子改字",
                "别人在主城点你的牌子就能传到你的店",
                "每人一块 · 剩 " + plugin.settings().renewWithinDays() + " 天内能续租 · 不退款"), false));
        inv.setItem(49, item(only ? Material.LIME_DYE : Material.GRAY_DYE, only ? "只看营业中：开" : "只看营业中：关",
                NamedTextColor.GREEN, List.of("点一下切换"), false));
        inv.setItem(53, item(Material.BARRIER, "关闭", NamedTextColor.RED, List.of(), false));
        p.openInventory(inv);
    }

    void openPick(Player p, LandHook.Claim claim) {
        Holder h = new Holder(Kind.PICK, 0, claim);
        Inventory inv = Bukkit.createInventory(h, 54, Component.text("选一块空牌子"));
        h.inv = inv;
        for (int no = 1; no <= 24; no++) {
            inv.setItem(index(no), slotIcon(p, plugin.slot(no), true));
        }
        inv.setItem(49, item(Material.COMPASS, "传送点", NamedTextColor.AQUA, List.of(claim.where()), false));
        inv.setItem(53, item(Material.BARRIER, "取消", NamedTextColor.RED, List.of(), false));
        p.openInventory(inv);
    }

    void openConfirm(Player p, int no, LandHook.Claim claim) {
        Holder h = new Holder(Kind.CONFIRM, no, claim);
        Inventory inv = Bukkit.createInventory(h, 27, Component.text("确认租 " + BoardPlugin.two(no) + " 号"));
        h.inv = inv;
        Settings c = plugin.settings();
        long until = System.currentTimeMillis() + c.days() * c.dayMillis();
        inv.setItem(13, item(Material.OAK_SIGN, BoardPlugin.two(no) + " 号 · " + Signs.fmt(c.price()) + " 金币 · "
                + c.days() + " 天", NamedTextColor.GOLD, List.of("到 " + plugin.date(until),
                "传送点：" + claim.where(), "不退款"), false));
        inv.setItem(11, item(Material.LIME_CONCRETE, "确认租下", NamedTextColor.GREEN,
                List.of("扣 " + Signs.fmt(c.price()) + " 金币"), false));
        inv.setItem(15, item(Material.RED_CONCRETE, "取消", NamedTextColor.RED, List.of(), false));
        p.openInventory(inv);
    }

    void openMine(Player p) {
        Slot s = plugin.slotOf(p.getUniqueId());
        if (s == null) {
            plugin.msg(p, "<yellow>你还没有租告示牌。到你的店门口输入 /ggl zu");
            return;
        }
        Holder h = new Holder(Kind.MINE, s.no, null);
        Inventory inv = Bukkit.createInventory(h, 27, Component.text("我的告示牌 · " + BoardPlugin.two(s.no) + " 号"));
        h.inv = inv;
        Settings c = plugin.settings();
        boolean res = Slot.KIND_RES.equals(s.warpKind);
        inv.setItem(4, slotIcon(p, s, false));
        inv.setItem(10, item(Material.CLOCK, "续租", NamedTextColor.GREEN, List.of(
                plugin.canRenew(s) ? "点一下续 " + c.days() + " 天，" + Signs.fmt(c.price()) + " 金币"
                        : "剩 " + c.renewWithinDays() + " 天以内才能续（现在剩 " + plugin.daysLeft(s) + " 天）"), false));
        inv.setItem(11, item(Material.OAK_SIGN, "改字", NamedTextColor.YELLOW, List.of("打开改字框"), false));
        inv.setItem(12, item(Material.COMPASS, "重设传送点", NamedTextColor.AQUA, res
                ? List.of("同一块领地里换门口：直接 /res tpset", "换到另一块领地：站在新领地里 /ggl sheding")
                : List.of("站到新位置输入 /ggl sheding"), false));
        inv.setItem(13, item(s.autoRenew ? Material.LIME_DYE : Material.GRAY_DYE,
                "自动续租：" + (s.autoRenew ? "开" : "关"), NamedTextColor.GREEN, List.of("点一下切换"), false));
        inv.setItem(14, item(s.closed ? Material.RED_DYE : Material.LIME_DYE, s.closed ? "打烊中（点一下开张）" : "营业中（点一下打烊）",
                NamedTextColor.GOLD, List.of(), false));
        inv.setItem(15, item(Material.ENDER_PEARL, "传到我的店", NamedTextColor.LIGHT_PURPLE,
                List.of("只在主城里能用"), false));
        inv.setItem(16, item(Material.TNT, "退租", NamedTextColor.RED, List.of("潜行左键确认 · 不退钱"), false));
        inv.setItem(22, item(Material.ARROW, "返回", NamedTextColor.GRAY, List.of(), false));
        p.openInventory(inv);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof Holder) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Holder h)) {
            return;
        }
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p) || e.getClickedInventory() != e.getInventory()) {
            return;
        }
        int raw = e.getRawSlot();
        ClickType click = e.getClick();
        switch (h.kind) {
            case MAIN -> clickMain(p, raw, click);
            case PICK -> {
                if (raw == 53) {
                    p.closeInventory();
                    return;
                }
                int no = slotAt(raw);
                if (no > 0 && plugin.slot(no).isEmpty()) {
                    openConfirm(p, no, h.claim);
                }
            }
            case CONFIRM -> {
                if (raw == 11) {
                    p.closeInventory();
                    plugin.confirmRent(p, h.slot);
                } else if (raw == 15) {
                    p.closeInventory();
                }
            }
            case MINE -> clickMine(p, raw, click);
            default -> { }
        }
    }

    private void clickMain(Player p, int raw, ClickType click) {
        if (raw == 53) {
            p.closeInventory();
            return;
        }
        if (raw == 45) {
            openMine(p);
            return;
        }
        if (raw == 47) {
            return;
        }
        if (raw == 49) {
            if (!onlyOpen.remove(p.getUniqueId())) {
                onlyOpen.add(p.getUniqueId());
            }
            openMain(p);
            return;
        }
        int no = slotAt(raw);
        if (no <= 0) {
            return;
        }
        Slot s = plugin.slot(no);
        if (s.isEmpty()) {
            p.closeInventory();
            plugin.pick(p, no);
            return;
        }
        if (click.isRightClick()) {
            p.closeInventory();
            BoardListener.details(plugin, p, s);
            return;
        }
        if (click == ClickType.SHIFT_LEFT && p.getUniqueId().equals(s.owner)) {
            p.closeInventory();
            EditDialog.open(plugin, p, s);
            return;
        }
        p.closeInventory();
        plugin.teleports().start(p, no);
    }

    private void clickMine(Player p, int raw, ClickType click) {
        switch (raw) {
            case 10 -> {
                p.closeInventory();
                plugin.renew(p);
            }
            case 11 -> {
                p.closeInventory();
                Slot s = plugin.slotOf(p.getUniqueId());
                if (s != null) {
                    EditDialog.open(plugin, p, s);
                }
            }
            case 12 -> {
                p.closeInventory();
                plugin.msg(p, "<gray>站到新的店门口输入 <white>/ggl sheding</white>");
            }
            case 13 -> {
                plugin.toggleAuto(p);
                openMine(p);
            }
            case 14 -> {
                plugin.toggleClosed(p);
                openMine(p);
            }
            case 15 -> {
                p.closeInventory();
                Slot s = plugin.slotOf(p.getUniqueId());
                if (s != null) {
                    plugin.teleports().start(p, s.no);
                }
            }
            case 16 -> {
                if (click == ClickType.SHIFT_LEFT) {
                    p.closeInventory();
                    plugin.cancel(p);
                } else {
                    plugin.msg(p, "<yellow>退租不退钱，确定的话潜行左键这个按钮");
                }
            }
            case 22 -> openMain(p);
            default -> { }
        }
    }
}
