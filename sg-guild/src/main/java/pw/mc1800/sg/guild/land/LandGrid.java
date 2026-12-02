package pw.mc1800.sg.guild.land;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiPredicate;

/**
 * 公会世界的网格：格子 (gx, gz) 的中心 = (gx × spacing + offset, gz × spacing + offset)。
 * 默认 spacing 512、offset 256，这样每个格子正好是一个 region 文件（r.gx.gz.mca）。
 * 一块边长 side 的地覆盖 [中心 - side/2, 中心 + side/2 - 1]。纯计算，方便单元测试。
 */
public record LandGrid(int spacing, int offset) {

    public int centerX(int gx) {
        return gx * spacing + offset;
    }

    public int centerZ(int gz) {
        return gz * spacing + offset;
    }

    /** 方块坐标所在的格子。 */
    public int cellOf(int blockCoord) {
        return Math.floorDiv(blockCoord - offset + spacing / 2, spacing);
    }

    public int min(int center, int side) {
        return center - side / 2;
    }

    public int max(int center, int side) {
        return center - side / 2 + side - 1;
    }

    /** 方块 (x, z) 是否在格子 (gx, gz) 上边长 side 的地里。 */
    public boolean inside(int gx, int gz, int side, int x, int z) {
        int cx = centerX(gx);
        int cz = centerZ(gz);
        return x >= min(cx, side) && x <= max(cx, side) && z >= min(cz, side) && z <= max(cz, side);
    }

    /** 按螺旋顺序找第一个空格子：(0,0)，然后一圈一圈往外。 */
    public int[] nextFree(BiPredicate<Integer, Integer> used) {
        for (int ring = 0; ring < 10_000; ring++) {
            for (int[] cell : ring(ring)) {
                if (!used.test(cell[0], cell[1])) {
                    return cell;
                }
            }
        }
        throw new IllegalStateException("公会世界格子用完了");
    }

    /** 第 r 圈的所有格子（r=0 只有原点）。 */
    static List<int[]> ring(int r) {
        List<int[]> cells = new ArrayList<>();
        if (r == 0) {
            cells.add(new int[]{0, 0});
            return cells;
        }
        for (int x = -r; x <= r; x++) {
            cells.add(new int[]{x, -r});
        }
        for (int z = -r + 1; z <= r; z++) {
            cells.add(new int[]{r, z});
        }
        for (int x = r - 1; x >= -r; x--) {
            cells.add(new int[]{x, r});
        }
        for (int z = r - 1; z > -r; z--) {
            cells.add(new int[]{-r, z});
        }
        return cells;
    }

    /** 从边长 from 扩到 to 的价格（from = 0 表示第一次买）。 */
    public static double price(int from, int to, double perBlock) {
        return ((double) to * to - (double) from * from) * perBlock;
    }
}
