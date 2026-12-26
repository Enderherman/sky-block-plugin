package pw.mc1800.sg.yewai;

import com.magmaguy.betterstructures.api.BuildPasteCompleteEvent;
import com.magmaguy.betterstructures.api.BuildPlaceEvent;
import com.magmaguy.betterstructures.api.ChestFillEvent;
import com.magmaguy.betterstructures.config.generators.GeneratorConfigFields.StructureType;
import com.magmaguy.betterstructures.buildingfitter.FitAnything;
import com.sk89q.worldedit.extent.clipboard.Clipboard;
import com.sk89q.worldedit.math.BlockVector3;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.World;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.generator.structure.GeneratedStructure;
import org.bukkit.generator.structure.Structure;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 接 BetterStructures 的事件；没装它时这个类不会被加载。 */
final class RuinHook implements Listener {

    /** 贴建筑时会顺手清树、垫地基，多留几格。 */
    private static final double MARGIN = 4;
    private static final Registry<Structure> STRUCTURES = RegistryAccess.registryAccess().getRegistry(RegistryKey.STRUCTURE);

    private final YewaiPlugin plugin;
    private final Map<String, List<BlockVector3>> beds = new HashMap<>();

    RuinHook(YewaiPlugin plugin) {
        this.plugin = plugin;
    }

    /** 限世界主要靠 BetterStructures 的 ValidWorlds.yml，这里再拦一道；会盖到要塞、古城这些原版建筑的也不让放。有的建筑这时还没填位置，那就只能放行。 */
    @EventHandler
    public void onPlace(BuildPlaceEvent e) {
        FitAnything f = e.getFitAnything();
        Location at = f.getLocation();
        if (at == null) {
            return;
        }
        if (!plugin.allowed(at.getWorld())) {
            e.setCancelled(true);
            return;
        }
        BlockVector3 size = f.getSchematicClipboard().getDimensions();
        Vector low = at.toVector().add(f.getSchematicOffset());
        String hit = vanilla(at.getWorld(), BoundingBox.of(low, low.clone().add(new Vector(size.x(), size.y(), size.z()))).expand(MARGIN));
        if (hit != null) {
            e.setCancelled(true);
            plugin.ruins().skipped(hit);
        }
    }

    /** 这块地方碰到了哪种原版建筑（按每个房间算，不按整座的外框；村庄房子之间也不能插，按整个村子算），没有返回 null。 */
    private String vanilla(World w, BoundingBox box) {
        List<String> ignore = plugin.getConfig().getStringList("ruins.ignore-structures");
        for (int x = (int) Math.floor(box.getMinX()) >> 4; x <= (int) Math.floor(box.getMaxX()) >> 4; x++) {
            for (int z = (int) Math.floor(box.getMinZ()) >> 4; z <= (int) Math.floor(box.getMaxZ()) >> 4; z++) {
                for (GeneratedStructure g : w.getStructures(x, z)) {
                    NamespacedKey key = STRUCTURES.getKey(g.getStructure());
                    String name = key == null ? "?" : key.getKey();
                    if (!ignore.contains(name) && g.getBoundingBox().overlaps(box)
                            && (name.startsWith("village") || g.getPieces().stream().anyMatch(p -> p.getBoundingBox().overlaps(box)))) {
                        return name;
                    }
                }
            }
        }
        return null;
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
            String build = e.getFitAnything().getSchematicContainer().getClipboardFilename().replace(".schem", "");
            plugin.ruins().tag(kind(w, t == null || t.isEmpty() ? StructureType.UNDEFINED : t.get(0)), build, e.getContainerLocations());
            plugin.ruins().tidy(BoundingBox.of(e.getLowestCorner(), e.getHighestCorner()).expand(1), w, beds(build, e));
        }
    }

    /** 这座建筑里床的位置。床没有方块实体，只能翻模板；每个模板只翻一次，记下相对最低角的偏移。 */
    private List<Location> beds(String build, BuildPasteCompleteEvent e) {
        List<BlockVector3> spots = beds.computeIfAbsent(build, k -> {
            Clipboard c = e.getFitAnything().getSchematicClipboard();
            List<BlockVector3> out = new ArrayList<>();
            for (BlockVector3 p : c.getRegion()) {
                if (c.getBlock(p).getBlockType().id().endsWith("_bed")) {
                    out.add(p.subtract(c.getMinimumPoint()));
                }
            }
            return out;
        });
        return spots.stream().map(p -> e.getLowestCorner().clone().add(p.x(), p.y(), p.z())).toList();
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
