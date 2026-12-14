package pw.mc1800.sg.visit;

import com.plotsquared.core.location.Location;
import com.plotsquared.core.plot.Plot;
import java.util.List;
import org.bukkit.entity.EntityType;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import com.destroystokyo.paper.event.entity.PreCreatureSpawnEvent;

/**
 * 刷铁塔：PlotSquared 把村民召唤铁傀儡（VILLAGE_DEFENSE）当成自然刷怪，natural_mob_spawning: false 时会拦掉。
 * 这里只放行 iron-golem-worlds 里、有主人的地皮上、村民召唤的铁傀儡，其它怪照样不刷（用户 12-14 要求）。
 */
final class GolemListener implements Listener {

    private final VisitPlugin plugin;

    GolemListener(VisitPlugin plugin) {
        this.plugin = plugin;
    }

    /** Paper 的预生成事件：PlotSquared 在这里就会先拦一次。 */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onPreSpawn(PreCreatureSpawnEvent e) {
        if (e.isCancelled() && e.getType() == EntityType.IRON_GOLEM
                && e.getReason() == CreatureSpawnEvent.SpawnReason.VILLAGE_DEFENSE && allowed(e.getSpawnLocation())) {
            e.setCancelled(false);
            e.setShouldAbortSpawn(false);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onSpawn(CreatureSpawnEvent e) {
        if (e.isCancelled() && e.getEntityType() == EntityType.IRON_GOLEM
                && e.getSpawnReason() == CreatureSpawnEvent.SpawnReason.VILLAGE_DEFENSE && allowed(e.getLocation())) {
            e.setCancelled(false);
        }
    }

    private boolean allowed(org.bukkit.Location l) {
        List<String> worlds = plugin.getConfig().getStringList("village-golem-worlds");
        if (worlds.isEmpty()) {
            worlds = List.of("jianzhu");
        }
        if (l.getWorld() == null || !worlds.contains(l.getWorld().getName())) {
            return false;
        }
        Plot plot = Location.at(l.getWorld().getName(), l.getBlockX(), l.getBlockY(), l.getBlockZ()).getPlot();
        return plot != null && plot.hasOwner(); // 公路、没人领的地皮不放行
    }
}
