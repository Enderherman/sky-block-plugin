package pw.mc1800.sg.quest;

import com.plotsquared.core.location.Location;
import com.plotsquared.core.plot.Plot;
import com.plotsquared.core.plot.Rating;
import com.plotsquared.core.util.query.PlotQuery;
import org.bukkit.Bukkit;
import org.bukkit.World;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** PlotSquared 接口，只在装了 PlotSquared 时调用。 */
final class PlotHook {

    record Entry(UUID owner, String id, String world, double avg, int raters, org.bukkit.Location home) {
    }

    private PlotHook() {
    }

    static int count(UUID owner) {
        return PlotQuery.newQuery().ownedBy(owner).count();
    }

    /** 某世界里所有有人打过分的地皮（合并地皮只算一次）。 */
    static List<Entry> rated(String world) {
        List<Entry> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Plot plot : PlotQuery.newQuery().allPlots().asList()) {
            if (!plot.getWorldName().equalsIgnoreCase(world) || plot.getOwner() == null) {
                continue;
            }
            Plot base = plot.getBasePlot(false);
            String key = base.getWorldName() + ";" + base.getId();
            if (!seen.add(key)) {
                continue;
            }
            Map<UUID, Rating> r = base.getRatings();
            if (r == null || r.isEmpty()) {
                continue;
            }
            out.add(new Entry(base.getOwner(), base.getId().toString(), base.getWorldName(),
                    base.getAverageRating(), r.size(), bukkit(base.getHomeSynchronous())));
        }
        return out;
    }

    static int clearRatings(String world) {
        int n = 0;
        for (Plot plot : PlotQuery.newQuery().allPlots().asList()) {
            if (plot.getWorldName().equalsIgnoreCase(world) && plot.hasRatings()) {
                plot.clearRatings();
                n++;
            }
        }
        return n;
    }

    private static org.bukkit.Location bukkit(Location l) {
        if (l == null) {
            return null;
        }
        World w = Bukkit.getWorld(l.getWorldName());
        return w == null ? null : new org.bukkit.Location(w, l.getX() + 0.5, l.getY(), l.getZ() + 0.5, l.getYaw(), l.getPitch());
    }
}
