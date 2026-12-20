package pw.mc1800.sg.board.land;

import com.plotsquared.core.database.DBFunc;
import com.plotsquared.core.plot.Plot;
import com.plotsquared.core.plot.flag.implementations.DenyTeleportFlag;
import java.util.List;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.entity.Player;

/** 建筑世界：PlotSquared 地皮，只认地皮主人（照 SG-Visit 的写法）。 */
public final class PlotHook implements LandHook {

    private final List<String> worlds;
    private final boolean allowTrusted;

    public PlotHook(List<String> worlds, boolean allowTrusted) {
        this.worlds = worlds;
        this.allowTrusted = allowTrusted;
    }

    @Override
    public String name() {
        return "PlotSquared";
    }

    @Override
    public boolean handles(String world) {
        return worlds.contains(world);
    }

    private static Plot plotAt(Location loc) {
        Plot p = com.plotsquared.core.location.Location
                .at(loc.getWorld().getName(), loc.getBlockX(), loc.getBlockY(), loc.getBlockZ()).getPlot();
        return p == null ? null : p.getBasePlot(false);
    }

    private boolean mine(Plot plot, UUID who) {
        if (plot == null || !plot.hasOwner()) {
            return false;
        }
        if (plot.isOwner(who)) {
            return true;
        }
        return allowTrusted && plot.getTrusted().contains(who);
    }

    @Override
    public Claim claim(Player owner, Location here) {
        Plot plot = plotAt(here);
        if (plot == null) {
            return Claim.deny("这里是公路，传送点只能设在你自己的地皮里");
        }
        if (!mine(plot, owner.getUniqueId())) {
            return Claim.deny("这块地皮不是你的，传送点只能设在你自己的地皮里");
        }
        return new Claim(true, null, here, "feet", null, null,
                "建筑世界 地皮 " + plot.getId() + " (" + here.getBlockX() + ", " + here.getBlockY() + ", " + here.getBlockZ() + ")");
    }

    @Override
    public TpCheck check(UUID owner, String world, Location stored, String resUuid, String resName, Player visitor) {
        if (stored == null) {
            return TpCheck.bad("世界没加载");
        }
        Plot plot = plotAt(stored);
        if (plot == null || !mine(plot, owner)) {
            return TpCheck.bad("你已不是这块地皮的主人");
        }
        UUID v = visitor.getUniqueId();
        if (!v.equals(owner) && !plot.isOwner(v) && !plot.isAdded(v)) {
            if (plot.isDenied(v) || plot.getDenied().contains(DBFunc.EVERYONE)) {
                return TpCheck.unwelcome();
            }
            DenyTeleportFlag.DeniedGroup g = plot.getFlag(DenyTeleportFlag.class);
            if (g != null && g != DenyTeleportFlag.DeniedGroup.NONE) {
                return TpCheck.unwelcome();
            }
        }
        return TpCheck.ok(stored);
    }
}
