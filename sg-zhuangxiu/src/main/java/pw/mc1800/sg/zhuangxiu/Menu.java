package pw.mc1800.sg.zhuangxiu;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/** 一个箱子界面：每一格挂一个点击动作，里面的东西拿不走。 */
abstract class Menu implements InventoryHolder {

    private final Inventory inv;
    private final Map<Integer, Consumer<ClickType>> acts = new HashMap<>();

    Menu(int rows, String title) {
        inv = Bukkit.createInventory(this, rows * 9, Text.c(title));
    }

    /** 重画整页。 */
    abstract void draw(Player p);

    final void open(Player p) {
        refresh(p);
        p.openInventory(inv);
    }

    final void refresh(Player p) {
        inv.clear();
        acts.clear();
        draw(p);
    }

    final void put(int slot, ItemStack it, Consumer<ClickType> act) {
        inv.setItem(slot, it);
        if (act != null) {
            acts.put(slot, act);
        }
    }

    final void click(int slot, ClickType type) {
        Consumer<ClickType> a = acts.get(slot);
        if (a != null) {
            a.accept(type);
        }
    }

    @Override
    public final Inventory getInventory() {
        return inv;
    }
}
