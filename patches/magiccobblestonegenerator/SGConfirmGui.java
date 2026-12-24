package world.bentobox.magiccobblestonegenerator.panels;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import world.bentobox.bentobox.BentoBox;
import world.bentobox.bentobox.api.user.User;

/** 圣光之城补丁：刷石机二次确认改为箱子菜单（绿色确认 / 红色取消），替代聊天输入。 */
public final class SGConfirmGui implements InventoryHolder {

    private static boolean registered = false;

    private final Inventory inventory;
    private final Consumer<Boolean> consumer;
    private final String successMessage;
    private boolean done = false;

    private SGConfirmGui(Consumer<Boolean> consumer, String question, String successMessage) {
        this.consumer = consumer;
        this.successMessage = successMessage;
        this.inventory = Bukkit.createInventory(this, 27, "§8请确认");
        ItemStack filler = item(Material.GRAY_STAINED_GLASS_PANE, " ", null);
        for (int i = 0; i < 27; i++) inventory.setItem(i, filler);
        List<String> qLore = new ArrayList<>();
        qLore.add(question == null ? "" : question);
        ItemStack yes = item(Material.LIME_STAINED_GLASS_PANE, "§a§l✔ 确认", qLore);
        ItemStack no = item(Material.RED_STAINED_GLASS_PANE, "§c§l✘ 取消", List.of("§7点击放弃"));
        for (int s : new int[]{9, 10, 11, 0, 1, 2, 18, 19, 20}) inventory.setItem(s, yes);
        for (int s : new int[]{15, 16, 17, 6, 7, 8, 24, 25, 26}) inventory.setItem(s, no);
        inventory.setItem(13, item(Material.PAPER, question == null ? "§e请确认" : question, null));
    }

    private static ItemStack item(Material m, String name, List<String> lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.setDisplayName(name);
        if (lore != null) meta.setLore(lore);
        it.setItemMeta(meta);
        return it;
    }

    @Override
    public Inventory getInventory() { return inventory; }

    public static void open(Consumer<Boolean> consumer, User user, String question, String successMessage) {
        ensureListener();
        Player p = user.getPlayer();
        if (p == null) return;
        SGConfirmGui gui = new SGConfirmGui(consumer, question, successMessage);
        Bukkit.getScheduler().runTask(BentoBox.getInstance(), () -> p.openInventory(gui.inventory));
    }

    private static synchronized void ensureListener() {
        if (registered) return;
        registered = true;
        Bukkit.getPluginManager().registerEvents(new Handler(), BentoBox.getInstance());
    }

    public static final class Handler implements Listener {
        @EventHandler(priority = EventPriority.LOWEST)
        public void onClick(InventoryClickEvent e) {
            if (!(e.getView().getTopInventory().getHolder() instanceof SGConfirmGui gui)) return;
            e.setCancelled(true);
            if (gui.done || e.getClickedInventory() != gui.inventory) return;
            ItemStack cur = e.getCurrentItem();
            if (cur == null) return;
            Boolean answer = null;
            if (cur.getType() == Material.LIME_STAINED_GLASS_PANE) answer = Boolean.TRUE;
            else if (cur.getType() == Material.RED_STAINED_GLASS_PANE) answer = Boolean.FALSE;
            if (answer == null) return;
            gui.done = true;
            final boolean a = answer;
            Player p = (Player) e.getWhoClicked();
            Bukkit.getScheduler().runTask(BentoBox.getInstance(), () -> {
                p.closeInventory();
                if (a && gui.successMessage != null && !gui.successMessage.isEmpty()) p.sendMessage(gui.successMessage);
                gui.consumer.accept(a);
            });
        }

        @EventHandler(priority = EventPriority.LOWEST)
        public void onDrag(InventoryDragEvent e) {
            if (e.getView().getTopInventory().getHolder() instanceof SGConfirmGui) e.setCancelled(true);
        }

        @EventHandler
        public void onClose(InventoryCloseEvent e) {
            if (e.getInventory().getHolder() instanceof SGConfirmGui gui) gui.done = true;
        }
    }
}
