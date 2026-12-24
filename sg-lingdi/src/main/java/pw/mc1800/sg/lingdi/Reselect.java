package pw.mc1800.sg.lingdi;

import com.bekvon.bukkit.residence.Residence;
import com.bekvon.bukkit.residence.selection.SelectionManager;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;

/**
 * 木锄圈地重选（要配合 Residence 的 SmartSelect: false，左键第一个角、右键对角）：
 * 潜行点一下清空选区；另一个角还留在别的世界、或者远得圈不了，就自动丢掉旧的那个角。
 */
final class Reselect implements Listener {

    private final LingdiPlugin plugin;

    Reselect(LingdiPlugin plugin) {
        this.plugin = plugin;
    }

    /** Residence 在 LOWEST 已经记下了这个角，这里在它后面收拾。 */
    @EventHandler
    public void onClick(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || e.getItem() == null || e.getAction() == Action.PHYSICAL
                || e.getItem().getType() != Material.matchMaterial(plugin.getConfig().getString("select.tool", "WOODEN_HOE"))) {
            return;
        }
        Player p = e.getPlayer();
        SelectionManager sm = Residence.getInstance().getSelectionManager();
        if (p.isSneaking()) {
            clear(p);
            return;
        }
        if (e.getClickedBlock() == null || !sm.hasPlacedBoth(p)) {
            return;
        }
        boolean left = e.getAction() == Action.LEFT_CLICK_BLOCK;
        Location at = e.getClickedBlock().getLocation();
        Location old = left ? sm.getSelection(p).getBaseLoc2() : sm.getSelection(p).getBaseLoc1();
        boolean moved = !at.getWorld().equals(old.getWorld());
        int max = plugin.getConfig().getInt("select.max-side", 200);
        if (!moved && Math.abs(at.getBlockX() - old.getBlockX()) < max && Math.abs(at.getBlockZ() - old.getBlockZ()) < max) {
            return;
        }
        sm.clearSelection(p);
        if (left) {
            sm.placeLoc1(p, at, false);
        } else {
            sm.placeLoc2(p, at, false);
        }
        String other = left ? "右键" : "左键";
        p.sendActionBar(Panel.text("&e已从这里重新选，再用" + other + "点对角"));
        Panel.say(p, (moved ? "&e之前选的角在别的世界，" : "&e离之前选的角超过 " + max + " 格，圈不了，") + "已从这里重新选。&f再用 &a" + other + " &f点对角");
    }

    static void clear(Player p) {
        Residence.getInstance().getSelectionManager().clearSelection(p);
        p.sendActionBar(Panel.text("&e选区已清空"));
        Panel.say(p, "&e选区已清空。&f拿木锄 &a左键 &f点一个角，&a右键 &f点对角");
    }
}
