package pw.mc1800.sg.icewater;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EnchantingInventory;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Free enchanting table(s) in the main city: the lapis slot (slot 1) is filled with 64 lapis while open
 * and can never be taken out. XP is still charged by vanilla. Other enchanting tables are untouched.
 */
final class FreeEnchant implements Listener {

    private static final int LAPIS_SLOT = 1;

    private record Pos(String world, int x, int y, int z) {
        @Override public String toString() { return world + " " + x + " " + y + " " + z; }
    }

    private final JavaPlugin plugin;
    private final List<Pos> tables = new ArrayList<>();

    FreeEnchant(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    /** Reads free-enchant.tables (list of {world,x,y,z}); falls back to free-enchant.world/x/y/z. */
    void load() {
        tables.clear();
        ConfigurationSection sec = plugin.getConfig().getConfigurationSection("free-enchant");
        if (sec == null || !sec.getBoolean("enabled", true)) return;
        List<Map<?, ?>> list = sec.getMapList("tables");
        if (list.isEmpty() && sec.contains("world")) {
            tables.add(new Pos(sec.getString("world"), sec.getInt("x"), sec.getInt("y"), sec.getInt("z")));
        }
        for (Map<?, ?> m : list) {
            tables.add(new Pos(String.valueOf(m.get("world")), num(m.get("x")), num(m.get("y")), num(m.get("z"))));
        }
        for (Pos p : tables) {
            plugin.getLogger().info("Free enchant table: " + p);
            World w = Bukkit.getWorld(p.world());
            if (w == null) {
                plugin.getLogger().warning("Free enchant table world not loaded: " + p.world());
                continue;
            }
            Material here = w.getBlockAt(p.x(), p.y(), p.z()).getType();
            if (here != Material.ENCHANTING_TABLE) {
                Material below = w.getBlockAt(p.x(), p.y() - 1, p.z()).getType();
                plugin.getLogger().warning("Free enchant table " + p + " is " + here + " (y-1 is " + below
                        + "), expected ENCHANTING_TABLE. Fix free-enchant in config.yml.");
            }
        }
    }

    private static int num(Object o) {
        return o instanceof Number n ? n.intValue() : Integer.parseInt(String.valueOf(o).trim());
    }

    private boolean isFree(Inventory inv) {
        if (!(inv instanceof EnchantingInventory) || tables.isEmpty()) return false;
        Location loc = inv.getLocation();
        if (loc == null || loc.getWorld() == null) return false;
        Block b = loc.getBlock();
        String wn = loc.getWorld().getName();
        for (Pos p : tables) {
            if (p.x() == b.getX() && p.y() == b.getY() && p.z() == b.getZ() && p.world().equals(wn)) return true;
        }
        return false;
    }

    private static void fill(Inventory inv) {
        ((EnchantingInventory) inv).setSecondary(new ItemStack(Material.LAPIS_LAZULI, 64));
    }

    private static void clear(Inventory inv) {
        ((EnchantingInventory) inv).setSecondary(null);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onOpen(InventoryOpenEvent e) {
        Inventory top = e.getInventory();
        if (!isFree(top)) return;
        fill(top);
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (e.getPlayer().getOpenInventory().getTopInventory() == top) fill(top);
        });
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(InventoryClickEvent e) {
        Inventory top = e.getView().getTopInventory();
        if (!isFree(top)) return;
        boolean touchesLapis = e.getRawSlot() == LAPIS_SLOT;
        // number-key / offhand swap targeting the lapis slot
        if (e.getRawSlot() == LAPIS_SLOT && (e.getClick() == ClickType.NUMBER_KEY || e.getClick() == ClickType.SWAP_OFFHAND)) touchesLapis = true;
        // double-click collect would pull lapis out of slot 1
        if (e.getAction() == InventoryAction.COLLECT_TO_CURSOR) touchesLapis = true;
        // shift-clicking lapis from the player inventory targets slot 1
        if (e.isShiftClick() && e.getRawSlot() >= top.getSize()) {
            ItemStack cur = e.getCurrentItem();
            if (cur != null && cur.getType() == Material.LAPIS_LAZULI) touchesLapis = true;
        }
        if (touchesLapis) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrag(InventoryDragEvent e) {
        if (isFree(e.getView().getTopInventory()) && e.getRawSlots().contains(LAPIS_SLOT)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEnchant(EnchantItemEvent e) {
        Inventory top = e.getInventory();
        if (!isFree(top)) return;
        Player p = e.getEnchanter();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (p.isOnline() && p.getOpenInventory().getTopInventory() == top) fill(top);
        });
    }

    /** Paper fires InventoryCloseEvent before the menu returns its items, so clearing here means nothing is handed back. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onClose(InventoryCloseEvent e) {
        if (isFree(e.getInventory())) clear(e.getInventory());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent e) {
        closeIfFree(e.getPlayer());
    }

    void shutdown() {
        for (Player p : Bukkit.getOnlinePlayers()) closeIfFree(p);
    }

    private void closeIfFree(HumanEntity p) {
        Inventory top = p.getOpenInventory().getTopInventory();
        if (isFree(top)) {
            clear(top);
            p.closeInventory();
        }
    }

    int count() { return tables.size(); }

    @Override public String toString() { return Objects.toString(tables); }
}
