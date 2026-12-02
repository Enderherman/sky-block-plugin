package pw.mc1800.sg.guild.land;

import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.plugin.Plugin;

import java.io.File;

/**
 * 生成初始公会岛。优先用 plugins/SG-Guild/islands/ 下的 schematic（需要 WorldEdit/FAWE）；
 * 没有就生成一个内置的小圆岛（草方块顶 + 泥土 + 石头，直径 = island-size），先当占位。
 */
public final class IslandBuilder {

    private final Plugin plugin;

    public IslandBuilder(Plugin plugin) {
        this.plugin = plugin;
    }

    public void build(World world, int cx, int y, int cz, int size, String schematic) {
        File file = new File(new File(plugin.getDataFolder(), "islands"), schematic);
        if (file.isFile() && plugin.getServer().getPluginManager().getPlugin("WorldEdit") != null
                || file.isFile() && plugin.getServer().getPluginManager().getPlugin("FastAsyncWorldEdit") != null) {
            try {
                WorldEditPaster.paste(file, world, cx, y, cz);
                return;
            } catch (Throwable t) {
                plugin.getLogger().warning("粘贴初始公会岛 " + file.getName() + " 失败，改用内置小岛：" + t);
            }
        }
        buildDefault(world, cx, y, cz, size);
    }

    /** 内置小岛：顶层草方块，往下两层泥土，再往下石头收尖。 */
    static void buildDefault(World world, int cx, int y, int cz, int size) {
        double r = size / 2.0;
        int ir = (int) Math.ceil(r);
        for (int dx = -ir; dx <= ir; dx++) {
            for (int dz = -ir; dz <= ir; dz++) {
                double dist = Math.sqrt(dx * dx + dz * dz);
                if (dist > r) {
                    continue;
                }
                world.getBlockAt(cx + dx, y, cz + dz).setType(Material.GRASS_BLOCK, false);
                int depth = 1 + (int) ((r - dist) * 0.8);
                for (int d = 1; d <= depth; d++) {
                    world.getBlockAt(cx + dx, y - d, cz + dz).setType(d <= 2 ? Material.DIRT : Material.STONE, false);
                }
            }
        }
    }
}
