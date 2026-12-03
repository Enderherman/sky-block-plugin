package pw.mc1800.sg.guild.land;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LandGridTest {

    private final LandGrid grid = new LandGrid(512, 256);

    @Test
    void priceTableMatchesDesign() {
        assertEquals(6_250, LandGrid.price(0, 50, 2.5));
        assertEquals(18_750, LandGrid.price(50, 100, 2.5));
        // 设计稿锚点：买到 100×100 累计正好 25000
        assertEquals(25_000, LandGrid.price(0, 50, 2.5) + LandGrid.price(50, 100, 2.5));
        double total = 0;
        int[] tiers = {50, 100, 150, 200, 250, 300};
        int from = 0;
        for (int t : tiers) {
            total += LandGrid.price(from, t, 2.5);
            from = t;
        }
        assertEquals(225_000, total);
    }

    @Test
    void maxSide500On1024Grid() {
        LandGrid g = new LandGrid(1024, 256);
        // 格子 (0,0) 中心不变，旧公会岛不用搬
        assertEquals(256, g.centerX(0));
        // 500×500 仍在 region 0（0..511）里；格子 1 在 region 2（1024..1535）里
        assertTrue(g.min(256, 500) >= 0 && g.max(256, 500) <= 511);
        assertTrue(g.min(g.centerX(1), 500) >= 1024 && g.max(g.centerX(1), 500) <= 1535);
        assertEquals(0, g.cellOf(g.max(256, 500)));
        assertEquals(1, g.cellOf(g.min(g.centerX(1), 500)));
        // 满级总价：500² × 2.5
        assertEquals(625_000, LandGrid.price(0, 500, 2.5));
        assertEquals(618_750, LandGrid.price(50, 500, 2.5));
    }

    @Test
    void cellCenterAndRegionAlignment() {
        assertEquals(256, grid.centerX(0));
        assertEquals(-256, grid.centerX(-1));
        // 一个格子 = 一个 region 文件：格子 0 覆盖 0..511
        assertEquals(0, grid.cellOf(0));
        assertEquals(0, grid.cellOf(511));
        assertEquals(1, grid.cellOf(512));
        assertEquals(-1, grid.cellOf(-1));
    }

    @Test
    void insideSquare() {
        // 中心 256，边长 50 → 231..280
        assertTrue(grid.inside(0, 0, 50, 231, 280));
        assertFalse(grid.inside(0, 0, 50, 230, 256));
        assertFalse(grid.inside(0, 0, 50, 256, 281));
        // 最大边长 300 不会越出 region
        assertTrue(grid.min(256, 300) >= 0);
        assertTrue(grid.max(256, 300) <= 511);
    }

    @Test
    void spiralSkipsUsedCells() {
        Set<String> used = new HashSet<>();
        assertArrayEquals(new int[]{0, 0}, grid.nextFree((x, z) -> used.contains(x + "," + z)));
        used.add("0,0");
        int[] next = grid.nextFree((x, z) -> used.contains(x + "," + z));
        assertEquals(1, Math.max(Math.abs(next[0]), Math.abs(next[1])));
        // 第 1 圈 8 个格子都不重复
        for (int i = 0; i < 8; i++) {
            int[] c = grid.nextFree((x, z) -> used.contains(x + "," + z));
            assertTrue(used.add(c[0] + "," + c[1]));
        }
        assertEquals(2, Math.max(Math.abs(grid.nextFree((x, z) -> used.contains(x + "," + z))[0]),
                Math.abs(grid.nextFree((x, z) -> used.contains(x + "," + z))[1])));
    }
}
