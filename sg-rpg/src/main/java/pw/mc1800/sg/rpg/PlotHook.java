package pw.mc1800.sg.rpg;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;

/** PlotSquared 是可选的：没装就当「不是自己的地皮」。 */
final class PlotHook {

    private PlotHook() {
    }

    static boolean isMember(Player p, Location loc) {
        if (Bukkit.getPluginManager().getPlugin("PlotSquared") == null) {
            return false;
        }
        try {
            return Impl.isMember(p, loc);
        } catch (Throwable t) {
            return false;
        }
    }

    private static final class Impl {
        static boolean isMember(Player p, Location loc) {
            com.plotsquared.core.location.Location l = com.plotsquared.core.location.Location.at(
                    loc.getWorld().getName(), loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());
            com.plotsquared.core.plot.Plot plot = l.getPlot();
            return plot != null && (plot.isOwner(p.getUniqueId()) || plot.isAdded(p.getUniqueId()));
        }
    }
}
