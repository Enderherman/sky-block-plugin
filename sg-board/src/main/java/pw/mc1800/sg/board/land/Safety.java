package pw.mc1800.sg.board.land;

import java.util.Set;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.type.Slab;
import org.bukkit.block.data.type.TrapDoor;

/** 传送点安全检查（B4.3）。返回 null 表示安全，否则是给玩家看的原因。 */
public final class Safety {

    private Safety() {}

    public static String check(Location loc, Set<Material> unsafeFloor) {
        World w = loc.getWorld();
        if (w == null) {
            return "世界没加载";
        }
        int y = loc.getBlockY();
        if (y < w.getMinHeight() + 2 || y >= w.getMaxHeight() - 1) {
            return "太高或太低了";
        }
        Block feet = loc.getBlock();
        Block head = feet.getRelative(0, 1, 0);
        Block floor = feet.getRelative(0, -1, 0);
        if (!floor.getType().isSolid() || unsafeFloor.contains(floor.getType())) {
            return "脚下不是能站稳的实心方块";
        }
        if (floor.getBlockData() instanceof Slab slab && slab.getType() == Slab.Type.BOTTOM) {
            // 下半台阶能站，只是不算整格
        }
        if (floor.getBlockData() instanceof TrapDoor td && td.getHalf() == Bisected.Half.TOP && !td.isOpen()) {
            return "脚下是活板门，站不稳";
        }
        if (!passable(feet) || !passable(head)) {
            return "脚下或头顶有方块、水或岩浆";
        }
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    Material m = feet.getRelative(dx, dy, dz).getType();
                    if (m == Material.LAVA || m == Material.FIRE || m == Material.SOUL_FIRE) {
                        return "旁边有岩浆或火";
                    }
                }
            }
        }
        return null;
    }

    private static boolean passable(Block b) {
        Material m = b.getType();
        if (m == Material.WATER || m == Material.LAVA || m == Material.FIRE || m == Material.SOUL_FIRE
                || m == Material.NETHER_PORTAL || m == Material.END_PORTAL || m == Material.END_GATEWAY
                || m == Material.POWDER_SNOW || m == Material.COBWEB || m == Material.SWEET_BERRY_BUSH) {
            return false;
        }
        return b.isPassable();
    }

    /** 对齐到方块中心，保留朝向。 */
    public static Location center(Location loc) {
        return new Location(loc.getWorld(), loc.getBlockX() + 0.5, loc.getBlockY(), loc.getBlockZ() + 0.5,
                loc.getYaw(), loc.getPitch());
    }
}
