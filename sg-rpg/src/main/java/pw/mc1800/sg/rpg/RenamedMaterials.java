package pw.mc1800.sg.rpg;

import io.lumine.mythic.bukkit.MythicBukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * MythicMobs 材料改了名字或说明以后，已经发出去的旧物品换成新样子，不然和新的叠不到一起。
 * 只管 gear.yml refresh-materials 里写的；进服、打开箱子或末影箱、捡起来时换，内部名和数量不变。
 */
final class RenamedMaterials implements Listener {

    private final RpgPlugin plugin;

    RenamedMaterials(RpgPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        refresh(e.getPlayer().getInventory());
    }

    /** 只动真箱子和末影箱，插件菜单里的图标不碰。 */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onOpen(InventoryOpenEvent e) {
        Inventory top = e.getInventory();
        if (top.getType() == InventoryType.ENDER_CHEST || top.getLocation() != null) {
            refresh(top);
        }
        refresh(e.getPlayer().getInventory());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent e) {
        if (e.getEntity() instanceof Player) {
            ItemStack now = renewed(e.getItem().getItemStack(), protos());
            if (now != null) {
                e.getItem().setItemStack(now);
            }
        }
    }

    private Map<String, ItemStack> protos() {
        Map<String, ItemStack> out = new LinkedHashMap<>();
        for (String id : plugin.gear().refreshMaterials()) {
            ItemStack proto = MythicBukkit.inst().getItemManager().getItemStack(id);
            if (proto != null) {
                out.put(id, proto);
            }
        }
        return out;
    }

    private void refresh(Inventory inv) {
        Map<String, ItemStack> protos = protos();
        if (protos.isEmpty()) {
            return;
        }
        ItemStack[] all = inv.getContents();
        for (int i = 0; i < all.length; i++) {
            ItemStack now = renewed(all[i], protos);
            if (now != null) {
                inv.setItem(i, now);
            }
        }
    }

    /** 是旧样子就给新的，不用换返回 null。 */
    private static ItemStack renewed(ItemStack it, Map<String, ItemStack> protos) {
        if (it == null || protos.values().stream().noneMatch(p -> p.getType() == it.getType())) {
            return null;
        }
        String id = GearItems.mythicType(it);
        ItemStack proto = id == null ? null : protos.get(id);
        if (proto == null || proto.isSimilar(it)) {
            return null;
        }
        ItemStack now = proto.clone();
        now.setAmount(it.getAmount());
        return now;
    }
}
