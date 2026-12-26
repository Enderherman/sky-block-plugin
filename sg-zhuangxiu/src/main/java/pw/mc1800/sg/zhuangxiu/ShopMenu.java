package pw.mc1800.sg.zhuangxiu;

import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.ItemStack;

import java.util.List;

/** 杂货铺：第一排选货架，中间四排是头颅，左键买 1 个，按住 Shift 买 8 个。 */
final class ShopMenu extends Menu {

    private static final int PAGE = 36;
    private static final int BULK = 8;

    private final ZhuangxiuPlugin plugin;
    private final List<Heads.Shelf> shelves;
    private int shelf;
    private int page;

    ShopMenu(ZhuangxiuPlugin plugin, List<Heads.Shelf> shelves) {
        super(6, "&0杂货铺 · 装饰头颅");
        this.plugin = plugin;
        this.shelves = shelves;
    }

    @Override
    void draw(Player p) {
        for (int i = 0; i < Math.min(9, shelves.size()); i++) {
            Heads.Shelf s = shelves.get(i);
            int to = i;
            put(i, Text.icon(s.icon(), "&e&l" + s.name(), i == shelf, "&f" + s.heads().size() + " 种，每个 &6" + s.price() + " &f金币"), t -> {
                shelf = to;
                page = 0;
                refresh(p);
            });
        }
        Heads.Shelf now = shelves.get(shelf);
        int pages = Math.max(1, (now.heads().size() + PAGE - 1) / PAGE);
        for (int i = 0; i < PAGE && page * PAGE + i < now.heads().size(); i++) {
            Heads.Head h = now.heads().get(page * PAGE + i);
            put(9 + i, Text.label(h.item().clone(), "&f&l" + h.name(), false,
                    "&f价格：&6" + now.price() + " &f金币", "", "&e左键买 1 个", "&eShift+左键买 " + BULK + " 个"),
                    t -> buy(p, h, now.price(), t));
        }
        if (page > 0) {
            put(45, Text.icon(Material.ARROW, "&e上一页", false), t -> turn(p, -1));
        }
        put(49, Text.icon(Material.GOLD_INGOT, "&f我的金币：&6" + String.format("%,d", (long) plugin.economy().getBalance(p)), false,
                "&f头颅放下后可以挖回来，名字还在", "&f也能戴在头上，或者放到盔甲架上"), null);
        if (page + 1 < pages) {
            put(53, Text.icon(Material.ARROW, "&e下一页 &f" + (page + 1) + "/" + pages, false), t -> turn(p, 1));
        }
    }

    private void turn(Player p, int by) {
        page += by;
        refresh(p);
    }

    private void buy(Player p, Heads.Head h, int price, ClickType t) {
        if (t != ClickType.LEFT && t != ClickType.SHIFT_LEFT) {
            return;
        }
        int n = t == ClickType.SHIFT_LEFT ? BULK : 1;
        ItemStack it = h.item().asQuantity(n);
        if (room(p, it) < n) {
            fail(p, "&c背包放不下了");
            return;
        }
        long cost = (long) price * n;
        if (!plugin.economy().withdrawPlayer(p, cost).transactionSuccess()) {
            fail(p, "&c金币不够，要 " + cost + " 金币");
            return;
        }
        p.getInventory().addItem(it);
        p.playSound(p, Sound.ENTITY_VILLAGER_YES, 0.6f, 1.2f);
        p.sendMessage(Text.c("&a买到 &f" + h.name() + " x" + n + "&a，花了 &6" + cost + " &a金币"));
        refresh(p);
    }

    private static int room(Player p, ItemStack it) {
        int free = 0;
        for (ItemStack s : p.getInventory().getStorageContents()) {
            free += s == null || s.isEmpty() ? it.getMaxStackSize() : s.isSimilar(it) ? Math.max(0, it.getMaxStackSize() - s.getAmount()) : 0;
        }
        return free;
    }

    private static void fail(Player p, String msg) {
        p.playSound(p, Sound.ENTITY_VILLAGER_NO, 0.6f, 1);
        p.sendMessage(Text.c(msg));
    }
}
