package pw.mc1800.sg.yewai;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/** 从玩家脚下按「怪能走的路」往外找落脚点：找到的位置一定走得到、放得下，不会卡在墙里。只看已加载的区块。 */
@SuppressWarnings("deprecation") // Block.getBlockKey 只当去重的键用
final class SpotFinder {

    private static final int MAX_NODES = 6000;
    private static final int[][] DIRS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    private SpotFinder() {
    }

    static List<Location> find(Location from, int min, int max, int height, boolean wide, int want, Random rnd) {
        World w = from.getWorld();
        int sx = from.getBlockX(), sz = from.getBlockZ(), sy = from.getBlockY();
        int start = Integer.MIN_VALUE;
        for (int d = 0; d <= 4 && start == Integer.MIN_VALUE; d++) {
            if (stand(w, sx, sy - d, sz, 1)) {
                start = sy - d;
            }
        }
        List<Location> out = new ArrayList<>();
        if (start == Integer.MIN_VALUE) {
            return out;
        }
        ArrayDeque<int[]> q = new ArrayDeque<>();
        Set<Long> seen = new HashSet<>();
        List<int[]> ok = new ArrayList<>();
        q.add(new int[]{sx, start, sz});
        seen.add(Block.getBlockKey(sx, start, sz));
        while (!q.isEmpty() && seen.size() < MAX_NODES) {
            int[] c = q.poll();
            int dx = c[0] - sx, dz = c[2] - sz;
            int d2 = dx * dx + dz * dz;
            if (d2 >= min * min && d2 <= max * max && (!wide || roomy(w, c[0], c[1], c[2], height))) {
                ok.add(c);
            }
            for (int[] dir : DIRS) {
                int nx = c[0] + dir[0], nz = c[2] + dir[1];
                int ex = nx - sx, ez = nz - sz;
                if (ex * ex + ez * ez > max * max || !w.isChunkLoaded(nx >> 4, nz >> 4)) {
                    continue;
                }
                // 反过来想：怪要能从这一格走回来，最多往上爬 1 格、往下跳 3 格
                for (int y = c[1] + 3; y >= c[1] - 1; y--) {
                    if (stand(w, nx, y, nz, height) && seen.add(Block.getBlockKey(nx, y, nz))) {
                        q.add(new int[]{nx, y, nz});
                    }
                }
            }
        }
        for (int i = 0; i < want && !ok.isEmpty(); i++) {
            int[] c = ok.get(rnd.nextInt(ok.size()));
            out.add(new Location(w, c[0] + 0.5, c[1], c[2] + 0.5));
        }
        return out;
    }

    private static boolean roomy(World w, int x, int y, int z, int height) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (!w.isChunkLoaded((x + dx) >> 4, (z + dz) >> 4)) {
                    return false;
                }
                for (int h = 0; h < height; h++) {
                    if (!free(w.getBlockAt(x + dx, y + h, z + dz))) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    private static boolean stand(World w, int x, int y, int z, int height) {
        if (y <= w.getMinHeight() || y + height >= w.getMaxHeight()) {
            return false;
        }
        Block floor = w.getBlockAt(x, y - 1, z);
        Material m = floor.getType();
        if (!floor.isSolid() || floor.isPassable() || m == Material.MAGMA_BLOCK || m == Material.CACTUS || m == Material.CAMPFIRE) {
            return false;
        }
        for (int h = 0; h < height; h++) {
            if (!free(w.getBlockAt(x, y + h, z))) {
                return false;
            }
        }
        return true;
    }

    private static boolean free(Block b) {
        Material m = b.getType();
        return b.isPassable() && !b.isLiquid() && m != Material.FIRE && m != Material.SOUL_FIRE
                && m != Material.POWDER_SNOW && m != Material.COBWEB && m != Material.SWEET_BERRY_BUSH && m != Material.WITHER_ROSE;
    }
}
