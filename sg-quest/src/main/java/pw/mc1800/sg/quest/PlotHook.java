package pw.mc1800.sg.quest;

import com.plotsquared.core.location.Location;
import com.plotsquared.core.database.DBFunc;
import com.plotsquared.core.plot.Plot;
import com.plotsquared.core.plot.Rating;
import com.plotsquared.core.plot.flag.implementations.DenyTeleportFlag;
import com.plotsquared.core.util.query.PlotQuery;
import org.bukkit.Bukkit;
import org.bukkit.World;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** PlotSquared 接口，只在装了 PlotSquared 时调用。 */
final class PlotHook {

    private PlotHook() {
    }

    static int count(UUID owner) {
        return PlotQuery.newQuery().ownedBy(owner).count();
    }

    /** 一块（合并后的）地皮。key 是「世界;x;y」。 */
    record Info(String key, String id, UUID owner, String alias) {
    }

    private static Info info(Plot base) {
        return new Info(base.getWorldName() + ";" + base.getId(), base.getId().toString(), base.getOwner(), base.getAlias());
    }

    /** 玩家脚下的有主地皮，路上或无主返回 null。 */
    static Info at(org.bukkit.Location l) {
        Plot plot = Location.at(l.getWorld().getName(), l.getBlockX(), l.getBlockY(), l.getBlockZ()).getOwnedPlot();
        return plot == null ? null : info(plot.getBasePlot(false));
    }

    private static Plot find(String key) {
        for (Plot plot : PlotQuery.newQuery().allPlots().asList()) {
            if (plot.getOwner() != null && plot.isBasePlot() && (plot.getWorldName() + ";" + plot.getId()).equals(key)) {
                return plot;
            }
        }
        return null;
    }

    static Info byKey(String key) {
        Plot p = find(key);
        return p == null ? null : info(p);
    }

    /** 主人、共同主人、被 add/trust 的人都算「自己人」，不能打分。 */
    static boolean insider(String key, UUID who) {
        Plot p = find(key);
        return p == null || p.isOwner(who) || p.isAdded(who);
    }

    /** 参观的落点。没设过传送点的地皮，默认落点在门口的路上：往地皮中心走，落在地皮里面，好弹打分条。 */
    static org.bukkit.Location home(String key) {
        Plot p = find(key);
        org.bukkit.Location l = p == null ? null : bukkit(p.getHomeSynchronous());
        if (l == null || inside(l, key)) {
            return l;
        }
        Location c = p.getCenterSynchronous();
        org.bukkit.util.Vector step = new org.bukkit.util.Vector(c.getX() + 0.5 - l.getX(), 0, c.getZ() + 0.5 - l.getZ());
        if (step.lengthSquared() < 1) {
            return l;
        }
        step.normalize();
        org.bukkit.Location in = l.clone();
        for (int i = 0; i < 24; i++) {
            in.add(step);
            if (inside(in, key)) {
                in.add(step.clone().multiply(2));
                in.setY(in.getWorld().getHighestBlockYAt(in) + 1);
                in.setDirection(step);
                return in;
            }
        }
        return l;
    }

    private static boolean inside(org.bukkit.Location l, String key) {
        Info i = at(l);
        return i != null && i.key().equals(key);
    }

    /** 这个人能去参观的别人的地皮：有主、不是自己人、没被拉黑、没禁止传送。 */
    static List<Info> visitable(String world, UUID who) {
        List<Info> out = new ArrayList<>();
        for (Plot p : PlotQuery.newQuery().allPlots().asList()) {
            if (p.getOwner() != null && p.isBasePlot() && p.getWorldName().equalsIgnoreCase(world)
                    && !p.isOwner(who) && !p.isAdded(who) && canVisit(p, who)) {
                out.add(info(p));
            }
        }
        return out;
    }

    static boolean canVisit(String key, UUID who) {
        Plot p = find(key);
        return p != null && (p.isOwner(who) || p.isAdded(who) || canVisit(p, who));
    }

    private static boolean canVisit(Plot p, UUID who) {
        if (p.isDenied(who) || p.getDenied().contains(DBFunc.EVERYONE)) {
            return false;
        }
        DenyTeleportFlag.DeniedGroup g = p.getFlag(DenyTeleportFlag.class);
        return g == null || g == DenyTeleportFlag.DeniedGroup.NONE;
    }

    /** 老的 PlotSquared 评分（/p rate），1.1.0 第一次启动时搬过来用。 */
    static Map<String, Map<UUID, Double>> oldRatings(String world) {
        Map<String, Map<UUID, Double>> out = new HashMap<>();
        for (Plot p : PlotQuery.newQuery().allPlots().asList()) {
            if (p.getOwner() == null || !p.isBasePlot() || !p.getWorldName().equalsIgnoreCase(world)) {
                continue;
            }
            Map<UUID, Rating> r = p.getRatings();
            if (r == null || r.isEmpty()) {
                continue;
            }
            Map<UUID, Double> m = new HashMap<>();
            r.forEach((id, v) -> m.put(id, v.getAverageRating()));
            out.put(p.getWorldName() + ";" + p.getId(), m);
        }
        return out;
    }

    private static org.bukkit.Location bukkit(Location l) {
        if (l == null) {
            return null;
        }
        World w = Bukkit.getWorld(l.getWorldName());
        return w == null ? null : new org.bukkit.Location(w, l.getX() + 0.5, l.getY(), l.getZ() + 0.5, l.getYaw(), l.getPitch());
    }
}
