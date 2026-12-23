package pw.mc1800.sg.carry;

import com.plotsquared.bukkit.util.BukkitEntityUtil;
import com.plotsquared.core.plot.Plot;
import com.plotsquared.core.plot.flag.implementations.AnimalCapFlag;
import org.bukkit.Location;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;

/** 只在装了 PlotSquared 时调用。地皮上只有主人和 trust/add 的人能抱；路上一律不行。 */
final class PlotHook {
    private PlotHook() {
    }

    static boolean canCarry(Player p, Location loc) {
        Plot plot = plotAt(loc);
        return plot != null && plot.isAdded(p.getUniqueId());
    }

    /** 这块地皮再多一只 type 就超过 PlotSquared 的生物上限（animal-cap 等）时返回上限数字，否则返回 -1。 */
    static int fullCap(EntityType type, Location loc) {
        Plot plot = plotAt(loc);
        if (plot == null || !BukkitEntityUtil.checkEntity(type, plot)) {
            return -1;
        }
        return plot.getFlag(AnimalCapFlag.class);
    }

    private static Plot plotAt(Location loc) {
        return com.plotsquared.core.location.Location.at(loc.getWorld().getName(), loc.getBlockX(), loc.getBlockY(), loc.getBlockZ()).getOwnedPlot();
    }
}
