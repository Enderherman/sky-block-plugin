package pw.mc1800.sg.yewai;

import com.magmaguy.betterstructures.api.BuildPasteCompleteEvent;
import com.magmaguy.betterstructures.api.BuildPlaceEvent;
import com.magmaguy.betterstructures.api.ChestFillEvent;
import com.magmaguy.betterstructures.config.generators.GeneratorConfigFields.StructureType;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

import java.util.List;

/** 接 BetterStructures 的事件；没装它时这个类不会被加载。 */
final class RuinHook implements Listener {

    private final YewaiPlugin plugin;

    RuinHook(YewaiPlugin plugin) {
        this.plugin = plugin;
    }

    /** 主要靠 BetterStructures 的 ValidWorlds.yml 限世界，这里再拦一道；有的建筑这时还没填位置，那就只能放行。 */
    @EventHandler
    public void onPlace(BuildPlaceEvent e) {
        Location at = e.getFitAnything().getLocation();
        if (at != null && !plugin.allowed(at.getWorld())) {
            e.setCancelled(true);
        }
    }

    /** 箱子不用它自带的战利品表，木桶里的食物照旧。 */
    @EventHandler
    public void onFill(ChestFillEvent e) {
        if (Ruins.isBox(e.getContainer())) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onDone(BuildPasteCompleteEvent e) {
        World w = e.getLowestCorner().getWorld();
        if (plugin.allowed(w)) {
            List<StructureType> t = e.getFitAnything().getSchematicContainer().getGeneratorConfigFields().getStructureTypes();
            plugin.ruins().tag(kind(w, t == null || t.isEmpty() ? StructureType.UNDEFINED : t.get(0)), e.getContainerLocations());
        }
    }

    private static String kind(World w, StructureType t) {
        return switch (w.getEnvironment()) {
            case NETHER -> "nether";
            case THE_END -> "end";
            default -> switch (t) {
                case UNDERGROUND_SHALLOW -> "shallow";
                case UNDERGROUND_DEEP -> "deep";
                case SKY -> "sky";
                case LIQUID_SURFACE -> "liquid";
                default -> "surface";
            };
        };
    }
}
