package pw.mc1800.sg.pve;

import io.lumine.mythic.bukkit.MythicBukkit;
import java.util.List;
import java.util.Set;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.CrafterCraftEvent;
import org.bukkit.event.inventory.BrewEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

/**
 * 用原版物品做外观的刷怪材料（星辉碎片 = 萤石粉，圣光之心 = 下界之星）：不能合成、酿造，不能上铁砧。
 * 材料换过外观的，玩家进服或打开箱子时把旧外观换成新的，数量不变。
 */
final class LootGuard implements Listener {

    private static final Set<String> DEFAULT = Set.of("SG_XingHui", "SG_ShengXin");

    private final PvePlugin plugin;

    LootGuard(PvePlugin plugin) {
        this.plugin = plugin;
    }

    /** 受管的材料返回内部名，别的返回 null。 */
    private String guarded(ItemStack it) {
        if (it == null || it.getType().isAir() || !it.hasItemMeta()) {
            return null;
        }
        String type = MythicBukkit.inst().getItemManager().getMythicTypeFromItem(it);
        if (type == null) {
            return null;
        }
        List<String> ids = plugin.getConfig().getStringList("loot-no-craft");
        return (ids.isEmpty() ? DEFAULT.contains(type) : ids.contains(type)) ? type : null;
    }

    private boolean any(ItemStack[] items) {
        for (ItemStack it : items) {
            if (guarded(it) != null) {
                return true;
            }
        }
        return false;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onCraft(PrepareItemCraftEvent e) {
        if (any(e.getInventory().getMatrix())) {
            e.getInventory().setResult(null);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCrafter(CrafterCraftEvent e) {
        if (e.getBlock().getState() instanceof org.bukkit.block.Crafter c && any(c.getInventory().getContents())) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBrew(BrewEvent e) {
        if (guarded(e.getContents().getIngredient()) != null) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onAnvil(PrepareAnvilEvent e) {
        if (any(e.getInventory().getContents())) {
            e.setResult(null);
        }
    }

    // ---------- 旧外观换新 ----------

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        refresh(e.getPlayer().getInventory());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onOpen(InventoryOpenEvent e) {
        if (!(e.getPlayer() instanceof Player p)) {
            return;
        }
        refresh(p.getInventory());
        Inventory top = e.getInventory();
        if (top.getLocation() != null || top.equals(p.getEnderChest())) { // 只动真箱子和末影箱，不动插件菜单
            refresh(top);
        }
    }

    private void refresh(Inventory inv) {
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack it = inv.getItem(i);
            String type = guarded(it);
            if (type == null) {
                continue;
            }
            ItemStack now = MythicBukkit.inst().getItemManager().getItemStack(type, it.getAmount());
            if (now != null && now.getType() != it.getType() && now.getAmount() == it.getAmount()) {
                inv.setItem(i, now);
            }
        }
    }
}
