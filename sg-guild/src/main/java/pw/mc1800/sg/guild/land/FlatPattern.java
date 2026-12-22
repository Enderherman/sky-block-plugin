package pw.mc1800.sg.guild.land;

import org.bukkit.Material;

/**
 * 平地公会世界（生存区用）的地形规则：地面 groundY 是草方块，下面泥土、石头，最底基岩；
 * 格子之间是宽 roadWidth 的公路：中间 5 格石砖，两边草地，路边每 16 格一盏路灯。
 * 生成器和「解散后恢复平地」共用这一份规则。
 */
public record FlatPattern(LandGrid grid, int groundY, int roadWidth, int minY) {

    /** 在公路带里的位置 0..roadWidth-1；不在公路上返回 -1。 */
    public int roadPos(int coord) {
        int half = grid.spacing() / 2;
        int local = Math.floorMod(coord - grid.offset() - half + roadWidth / 2, grid.spacing());
        return local < roadWidth ? local : -1;
    }

    private boolean lane(int pos) {
        int start = (roadWidth - 5) / 2;
        return pos >= start && pos < start + 5;
    }

    public Material at(int x, int y, int z) {
        if (y <= minY) {
            return Material.BEDROCK;
        }
        if (y < groundY - 3) {
            return Material.STONE;
        }
        if (y < groundY) {
            return Material.DIRT;
        }
        int rx = roadPos(x);
        int rz = roadPos(z);
        if (y == groundY) {
            if (lane(rx) || lane(rz)) {
                return Material.STONE_BRICKS;
            }
            return Material.GRASS_BLOCK;
        }
        // 路灯：只在一条路上（不在十字路口），路两边第 2 格，每 16 格一盏
        boolean lampX = rx >= 0 && rz < 0 && (rx == 1 || rx == roadWidth - 2) && Math.floorMod(z, 16) == 8;
        boolean lampZ = rz >= 0 && rx < 0 && (rz == 1 || rz == roadWidth - 2) && Math.floorMod(x, 16) == 8;
        if (lampX || lampZ) {
            if (y == groundY + 1 || y == groundY + 2) {
                return Material.SPRUCE_FENCE;
            }
            if (y == groundY + 3) {
                return Material.LANTERN;
            }
        }
        return Material.AIR;
    }

    /** 这个高度以上全是空气（用来跳过空区块段）。 */
    public int topSolid() {
        return groundY + 3;
    }
}
