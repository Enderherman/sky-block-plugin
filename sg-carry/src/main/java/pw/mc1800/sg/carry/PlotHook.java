package pw.mc1800.sg.carry;

import com.plotsquared.core.plot.Plot;
import org.bukkit.Location;
import org.bukkit.entity.Player;

/** 只在装了 PlotSquared 时调用。地皮上只有主人和 trust/add 的人能抱；路上一律不行。 */
final class PlotHook {
    private PlotHook() {
    }

    static boolean canCarry(Player p, Location loc) {
        Plot plot = com.plotsquared.core.location.Location.at(loc.getWorld().getName(), loc.getBlockX(), loc.getBlockY(), loc.getBlockZ()).getOwnedPlot();
        return plot != null && plot.isAdded(p.getUniqueId());
    }
}
