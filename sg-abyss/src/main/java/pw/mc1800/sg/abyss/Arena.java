package pw.mc1800.sg.abyss;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Biome;
import org.bukkit.block.data.BlockData;
import org.bukkit.generator.BiomeProvider;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.generator.WorldInfo;

import java.util.List;
import java.util.Random;

/**
 * 塔里的房间。房间形状在启动时算好，由世界生成器直接写进区块，所以不用搭建、也不用存盘。
 * 每个名额（slot）一条，沿 z 方向排 28 间：6 种场景 × 3 种摆设 + 6 个首领大厅 + 宝箱、商人、营地、奇遇各一间。
 * 改了房间的样子就要换 Z0：以前跑过的区块可能已经存进世界文件，不会重新生成。
 */
final class Arena extends ChunkGenerator {

    static final int LAYOUTS = 3;
    static final String[] SCENES = {"荒废墓园", "熔火锻场", "霜寒冰窟", "幽匿深窟", "沉没神殿", "裂隙回廊"};
    static final int NORMAL = SCENES.length * LAYOUTS;
    /** 从这里开始是不打怪的房间，顺序和 QUIET 一致。 */
    static final int UTIL = NORMAL + SCENES.length;
    static final List<Room> QUIET = List.of(Room.CHEST, Room.SHOP, Room.CAMP, Room.EVENT);
    static final int ROOMS = UTIL + QUIET.size();

    private static final int SLOT_GAP = 256;
    private static final int ROOM_GAP = 96;
    private static final int Z0 = 8192;      // 第一间房中心的 z，1.0 起用
    private static final int H = 20;          // 数组半宽
    private static final int R = 17;          // 可活动半径
    private static final int Y0 = 60;
    private static final int FLOOR = 64;      // 地板方块的 y，脚下是 65
    private static final int CEIL = 77;
    private static final int LAYERS = CEIL - Y0 + 2;

    private final BlockData[][][][] rooms = new BlockData[ROOMS][][][];

    Arena() {
        for (int i = 0; i < ROOMS; i++) {
            rooms[i] = build(i);
        }
    }

    // ---------- 坐标 ----------

    static Location center(World w, int slot, int room) {
        return new Location(w, slot * SLOT_GAP + 0.5, FLOOR + 1, Z0 + room * ROOM_GAP + 0.5);
    }

    static Location entry(World w, int slot, int room) {
        return center(w, slot, room).add(0, 0, room >= UTIL ? -6 : -13);
    }

    /** 点是不是在这间房的活动范围里。 */
    static boolean inside(Location l, int slot, int room) {
        double dx = l.getX() - slot * SLOT_GAP - 0.5;
        double dz = l.getZ() - Z0 - room * ROOM_GAP - 0.5;
        return Math.abs(dx) <= R + 1 && Math.abs(dz) <= R + 1 && l.getY() >= FLOOR && l.getY() < CEIL;
    }

    static int scene(int room) {
        return room < NORMAL ? room / LAYOUTS : room < UTIL ? room - NORMAL : SCENES.length;
    }

    /** 离 from 至少 min 格、能站人的随机点。 */
    static Location randomSpot(World w, int slot, int room, Location from, double min, Random rnd) {
        Location c = center(w, slot, room);
        for (int i = 0; i < 60; i++) {
            Location l = c.clone().add(rnd.nextInt(-13, 14), 0, rnd.nextInt(-13, 14));
            if ((from == null || l.distanceSquared(from) >= min * min) && open(l)) {
                return l;
            }
        }
        return c;
    }

    private static boolean open(Location l) {
        return l.getBlock().isPassable() && l.clone().add(0, 1, 0).getBlock().isPassable()
                && l.clone().add(0, 2, 0).getBlock().isPassable();
    }

    // ---------- 生成器 ----------

    @Override
    public void generateSurface(WorldInfo info, Random random, int chunkX, int chunkZ, ChunkData data) {
        for (int x = 0; x < 16; x++) {
            int wx = chunkX * 16 + x;
            int slot = Math.floorDiv(wx + SLOT_GAP / 2, SLOT_GAP);
            int dx = wx - slot * SLOT_GAP;
            if (slot < 0 || Math.abs(dx) > H) {
                continue;
            }
            for (int z = 0; z < 16; z++) {
                int wz = chunkZ * 16 + z;
                int room = Math.floorDiv(wz - Z0 + ROOM_GAP / 2, ROOM_GAP);
                int dz = wz - Z0 - room * ROOM_GAP;
                if (room < 0 || room >= ROOMS || Math.abs(dz) > H) {
                    continue;
                }
                BlockData[][][] r = rooms[room];
                for (int y = 0; y < LAYERS; y++) {
                    BlockData b = r[y][dx + H][dz + H];
                    if (b != null) {
                        data.setBlock(x, Y0 + y, z, b);
                    }
                }
            }
        }
    }

    @Override
    public boolean canSpawn(World world, int x, int z) {
        return true;
    }

    @Override
    public Location getFixedSpawnLocation(World world, Random random) {
        return center(world, 0, 0);
    }

    @Override
    public BiomeProvider getDefaultBiomeProvider(WorldInfo info) {
        return new BiomeProvider() {
            @Override
            public Biome getBiome(WorldInfo i, int x, int y, int z) {
                return Biome.THE_VOID;
            }

            @Override
            public List<Biome> getBiomes(WorldInfo i) {
                return List.of(Biome.THE_VOID);
            }
        };
    }

    // ---------- 搭房间 ----------

    private static final class B {
        final BlockData[][][] a = new BlockData[LAYERS][2 * H + 1][2 * H + 1];
        final Random rnd;

        B(long seed) {
            rnd = new Random(seed);
        }

        void set(int x, int y, int z, BlockData d) {
            if (Math.abs(x) <= H && Math.abs(z) <= H && y >= Y0 && y < Y0 + LAYERS) {
                a[y - Y0][x + H][z + H] = d;
            }
        }

        void set(int x, int y, int z, Material... mix) {
            set(x, y, z, mix[rnd.nextInt(mix.length)].createBlockData());
        }
    }

    private static boolean in(int scene, int x, int z) {
        if (scene == SCENES.length) {
            return x * x + z * z <= 9.5 * 9.5;
        }
        if (scene == 0 || scene == 4) {
            return Math.abs(x) <= R && Math.abs(z) <= R;
        }
        if (scene == 1 || scene == 5) {
            return Math.abs(x) <= R && Math.abs(z) <= R && Math.abs(x) + Math.abs(z) <= R + 8;
        }
        return x * x + z * z <= (R + 0.5) * (R + 0.5);
    }

    private static final Material[][] WALL = {
            {Material.DEEPSLATE_BRICKS, Material.DEEPSLATE_BRICKS, Material.CRACKED_DEEPSLATE_BRICKS, Material.DEEPSLATE_TILES},
            {Material.POLISHED_BLACKSTONE_BRICKS, Material.POLISHED_BLACKSTONE_BRICKS, Material.CRACKED_POLISHED_BLACKSTONE_BRICKS, Material.NETHER_BRICKS},
            {Material.PACKED_ICE, Material.PACKED_ICE, Material.BLUE_ICE, Material.SNOW_BLOCK},
            {Material.DEEPSLATE, Material.COBBLED_DEEPSLATE, Material.SCULK, Material.DEEPSLATE},
            {Material.PRISMARINE_BRICKS, Material.PRISMARINE, Material.PRISMARINE_BRICKS, Material.DARK_PRISMARINE},
            {Material.END_STONE_BRICKS, Material.PURPUR_BLOCK, Material.PURPUR_BLOCK, Material.OBSIDIAN},
            {Material.STRIPPED_SPRUCE_LOG, Material.SPRUCE_PLANKS, Material.STONE_BRICKS, Material.SPRUCE_PLANKS}};
    private static final Material[][] GROUND = {
            {Material.PODZOL, Material.COARSE_DIRT, Material.COARSE_DIRT, Material.ROOTED_DIRT, Material.GRAVEL},
            {Material.BLACKSTONE, Material.BLACKSTONE, Material.BASALT, Material.POLISHED_BLACKSTONE},
            {Material.SNOW_BLOCK, Material.SNOW_BLOCK, Material.SNOW_BLOCK, Material.CALCITE, Material.DIORITE},
            {Material.SCULK, Material.SCULK, Material.DEEPSLATE_TILES, Material.COBBLED_DEEPSLATE, Material.SMOOTH_BASALT},
            {Material.DARK_PRISMARINE, Material.PRISMARINE_BRICKS, Material.PRISMARINE_BRICKS, Material.SMOOTH_SANDSTONE},
            {Material.END_STONE, Material.END_STONE, Material.END_STONE_BRICKS, Material.PURPUR_BLOCK},
            {Material.SPRUCE_PLANKS, Material.SPRUCE_PLANKS, Material.STRIPPED_SPRUCE_WOOD}};
    private static final Material[] BOSS_RING = {Material.POLISHED_DEEPSLATE, Material.GILDED_BLACKSTONE, Material.LAPIS_BLOCK,
            Material.SMOOTH_QUARTZ, Material.GOLD_BLOCK, Material.CRYING_OBSIDIAN};
    private static final Material[] LAMP = {Material.SOUL_LANTERN, Material.SHROOMLIGHT, Material.SEA_LANTERN,
            Material.OCHRE_FROGLIGHT, Material.SEA_LANTERN, Material.PEARLESCENT_FROGLIGHT, Material.SHROOMLIGHT};

    private static BlockData[][][] build(int room) {
        boolean boss = room >= NORMAL && room < UTIL;
        int s = scene(room);
        B b = new B(1800L + room);
        for (int x = -H; x <= H; x++) {
            for (int z = -H; z <= H; z++) {
                boolean in = in(s, x, z);
                for (int y = Y0; y <= CEIL + 1; y++) {
                    if (!in) {
                        b.set(x, y, z, WALL[s]);
                    } else if (y < FLOOR) {
                        b.set(x, y, z, Material.BEDROCK);
                    } else if (y == FLOOR) {
                        b.set(x, y, z, GROUND[s]);
                    } else if (y >= CEIL) {
                        b.set(x, y, z, s == 0 ? new Material[]{Material.BLACK_CONCRETE} : WALL[s]);
                    }
                }
            }
        }
        if (room < UTIL) {
            lights(b, s);
        }
        if (room >= UTIL) {
            quiet(b, QUIET.get(room - UTIL));
        } else if (boss) {
            bossHall(b, s);
        } else if (s == 0) {
            graves(b, room % LAYOUTS);
        } else if (s == 1) {
            forge(b, room % LAYOUTS);
        } else if (s == 2) {
            ice(b, room % LAYOUTS);
        } else if (s == 3) {
            sculk(b, room % LAYOUTS);
        } else if (s == 4) {
            temple(b, room % LAYOUTS);
        } else {
            rift(b, room % LAYOUTS);
        }
        return b.a;
    }

    /** 顶上一圈灯 + 墙上灯柱，亮度够看清地面预警。 */
    private static void lights(B b, int s) {
        for (int x = -12; x <= 12; x += 6) {
            for (int z = -12; z <= 12; z += 6) {
                if (!in(s, x, z)) {
                    continue;
                }
                if (s == 0) {
                    BlockData chain = Bukkit.createBlockData("minecraft:iron_chain[axis=y]");
                    b.set(x, CEIL - 1, z, chain);
                    b.set(x, CEIL - 2, z, Bukkit.createBlockData("minecraft:soul_lantern[hanging=true]"));
                } else {
                    b.set(x, CEIL, z, LAMP[s]);
                }
            }
        }
    }

    /** 摆东西的位置：避开入口和正中。 */
    private static boolean free(int x, int z) {
        return !(Math.abs(x) <= 4 && z <= -8) && !(Math.abs(x) <= 3 && Math.abs(z) <= 3);
    }

    private static void graves(B b, int layout) {
        BlockData fenceDead = Material.DEAD_BUSH.createBlockData();
        int step = layout == 0 ? 5 : 6;
        for (int x = -15; x <= 15; x += step) {
            for (int z = -14; z <= 15; z += step) {
                int gx = x + (layout == 2 ? b.rnd.nextInt(-1, 2) : 0);
                int gz = z + (layout == 2 ? b.rnd.nextInt(-1, 2) : 0);
                if (!free(gx, gz) || b.rnd.nextInt(5) == 0) {
                    continue;
                }
                // 墓碑：一两格高，前面一块苔石
                b.set(gx, FLOOR + 1, gz, Material.STONE_BRICKS, Material.MOSSY_STONE_BRICKS, Material.CRACKED_STONE_BRICKS);
                if (b.rnd.nextBoolean()) {
                    b.set(gx, FLOOR + 2, gz, Material.STONE_BRICK_SLAB, Material.COBBLESTONE_SLAB);
                }
                b.set(gx, FLOOR, gz - 1, Material.MOSSY_COBBLESTONE);
                b.set(gx, FLOOR, gz - 2, Material.MOSSY_COBBLESTONE);
                if (b.rnd.nextInt(3) == 0) {
                    b.set(gx + 1, FLOOR, gz, Material.COARSE_DIRT);
                    b.set(gx + 1, FLOOR + 1, gz, fenceDead);
                }
            }
        }
        // 枯树
        int[][] trees = {{-11, 3}, {11, -3}, {8, 12}, {-9, -11}};
        for (int i = 0; i < 2 + layout && i < trees.length; i++) {
            int tx = trees[i][0];
            int tz = trees[i][1];
            for (int y = 1; y <= 6; y++) {
                b.set(tx, FLOOR + y, tz, Material.PALE_OAK_LOG);
            }
            BlockData ex = Bukkit.createBlockData("minecraft:pale_oak_log[axis=x]");
            BlockData ez = Bukkit.createBlockData("minecraft:pale_oak_log[axis=z]");
            b.set(tx + 1, FLOOR + 5, tz, ex);
            b.set(tx + 2, FLOOR + 6, tz, ex);
            b.set(tx - 1, FLOOR + 6, tz, ex);
            b.set(tx, FLOOR + 5, tz - 1, ez);
            b.set(tx, FLOOR + 7, tz + 1, ez);
        }
        if (layout == 1) {
            // 一间小墓室的四根残柱
            for (int[] q : new int[][]{{-6, 6}, {6, 6}, {-6, -5}, {6, -5}}) {
                for (int y = 1; y <= 4; y++) {
                    b.set(q[0], FLOOR + y, q[1], Material.DEEPSLATE_BRICKS, Material.CRACKED_DEEPSLATE_BRICKS);
                }
                b.set(q[0], FLOOR + 5, q[1], Material.SOUL_LANTERN);
            }
        }
    }

    private static void forge(B b, int layout) {
        // 玻璃下的岩浆沟：只好看，不会烫人
        for (int i = -R; i <= R; i++) {
            for (int w = 0; w <= 1; w++) {
                int x = layout == 0 ? i : layout == 1 ? 8 + w : i;
                int z = layout == 0 ? 6 + w : layout == 1 ? i : i + w;
                lava(b, x, z);
                if (layout == 1) {
                    lava(b, -9 + w, z);
                }
                if (layout == 2) {
                    lava(b, x, -x + w);
                }
            }
        }
        int[][][] pillars = {{{-9, 0}, {9, 0}, {0, 11}, {-8, -9}, {8, -9}},
                {{0, 8}, {-4, 13}, {4, 13}, {13, 0}, {-13, 0}},
                {{0, 11}, {11, 0}, {-11, 0}, {9, 12}, {-9, 12}}};
        for (int[] p : pillars[layout]) {
            for (int x = 0; x < 2; x++) {
                for (int z = 0; z < 2; z++) {
                    for (int y = 1; y < CEIL - FLOOR; y++) {
                        b.set(p[0] + x, FLOOR + y, p[1] + z, y == 4 ? new Material[]{Material.SHROOMLIGHT}
                                : new Material[]{Material.POLISHED_BASALT, Material.BASALT, Material.POLISHED_BLACKSTONE_BRICKS});
                    }
                }
            }
        }
        // 铁砧和炉子
        b.set(-13, FLOOR + 1, 9, Material.BLAST_FURNACE);
        b.set(-13, FLOOR + 1, 10, Material.BLAST_FURNACE);
        b.set(-12, FLOOR + 1, 7, Material.ANVIL);
        b.set(12, FLOOR + 1, 9, Material.CAULDRON);
    }

    private static void lava(B b, int x, int z) {
        if (in(1, x, z)) {
            b.set(x, FLOOR - 1, z, Material.LAVA);
            b.set(x, FLOOR, z, Material.ORANGE_STAINED_GLASS);
        }
    }

    private static void ice(B b, int layout) {
        int n = 7 + layout * 2;
        for (int i = 0; i < n; i++) {
            double ang = Math.PI * 2 * i / n + layout * 0.4;
            double rad = i % 2 == 0 ? 12.5 : 7.5;
            int cx = (int) Math.round(Math.cos(ang) * rad);
            int cz = (int) Math.round(Math.sin(ang) * rad);
            if (!free(cx, cz)) {
                continue;
            }
            int h = 3 + b.rnd.nextInt(4);
            for (int x = -1; x <= 1; x++) {
                for (int z = -1; z <= 1; z++) {
                    int hh = x == 0 && z == 0 ? h : Math.abs(x) + Math.abs(z) == 1 ? h / 2 : 0;
                    for (int y = 1; y <= hh; y++) {
                        b.set(cx + x, FLOOR + y, cz + z, Material.PACKED_ICE, Material.PACKED_ICE, Material.BLUE_ICE);
                    }
                }
            }
        }
        // 顶上垂下来的冰锥
        for (int i = 0; i < 30; i++) {
            int x = b.rnd.nextInt(-15, 16);
            int z = b.rnd.nextInt(-15, 16);
            if (in(2, x, z) && (x % 6 != 0 || z % 6 != 0)) {
                int h = 1 + b.rnd.nextInt(4);
                for (int y = 0; y < h; y++) {
                    b.set(x, CEIL - 1 - y, z, Material.PACKED_ICE);
                }
            }
        }
    }

    /** 幽匿深窟：石笋、骨架和幽匿脉络。 */
    private static void sculk(B b, int layout) {
        int n = 9 + layout * 2;
        for (int i = 0; i < n; i++) {
            double ang = Math.PI * 2 * i / n + layout * 0.7;
            double rad = i % 3 == 0 ? 7 : 12;
            int cx = (int) Math.round(Math.cos(ang) * rad);
            int cz = (int) Math.round(Math.sin(ang) * rad);
            if (!free(cx, cz)) {
                continue;
            }
            int h = 2 + b.rnd.nextInt(5);
            for (int y = 1; y <= h; y++) {
                b.set(cx, FLOOR + y, cz, Material.DEEPSLATE, Material.SCULK);
                if (y <= h / 2) {
                    b.set(cx + 1, FLOOR + y, cz, Material.DEEPSLATE, Material.SCULK);
                    b.set(cx, FLOOR + y, cz + 1, Material.DEEPSLATE);
                }
            }
            if (i % 4 == 1) {
                b.set(cx, FLOOR + h + 1, cz, Material.OCHRE_FROGLIGHT);
            }
        }
        if (layout == 1) {
            // 一排巨兽肋骨
            for (int z = 0; z <= 12; z += 4) {
                for (int side = -1; side <= 1; side += 2) {
                    for (int y = 1; y <= 5; y++) {
                        b.set(side * 9, FLOOR + y, z, Material.BONE_BLOCK);
                    }
                    b.set(side * 8, FLOOR + 6, z, Material.BONE_BLOCK);
                    b.set(side * 7, FLOOR + 7, z, Material.BONE_BLOCK);
                }
            }
        }
    }

    /** 沉没神殿：玻璃下的水渠和海晶石柱。 */
    private static void temple(B b, int layout) {
        BlockData water = Material.WATER.createBlockData();
        for (int i = -R; i <= R; i++) {
            for (int w = -1; w <= 1; w++) {
                int[][] at = layout == 0 ? new int[][]{{i, 9 + w}, {i, -6 + w}} : layout == 1 ? new int[][]{{9 + w, i}, {-9 + w, i}}
                        : new int[][]{{i, w}, {w, i}};
                for (int[] q : at) {
                    if (in(4, q[0], q[1])) {
                        b.set(q[0], FLOOR - 1, q[1], water);
                        b.set(q[0], FLOOR, q[1], Material.LIGHT_BLUE_STAINED_GLASS);
                    }
                }
            }
        }
        int[][][] pillars = {{{-11, 2}, {11, 2}, {-5, 13}, {5, 13}, {-11, -11}, {11, -11}},
                {{-5, 5}, {5, 5}, {-5, -5}, {5, -5}, {0, 13}},
                {{-8, 8}, {8, 8}, {-8, -8}, {8, -8}, {-13, 0}, {13, 0}}};
        for (int[] p : pillars[layout]) {
            for (int y = 1; y < CEIL - FLOOR; y++) {
                for (int x = 0; x < 2; x++) {
                    for (int z = 0; z < 2; z++) {
                        b.set(p[0] + x, FLOOR + y, p[1] + z, y == 1 || y == CEIL - FLOOR - 1 ? Material.DARK_PRISMARINE
                                : y == 5 ? Material.SEA_LANTERN : Material.PRISMARINE_BRICKS);
                    }
                }
            }
        }
    }

    /** 裂隙回廊：紫珀矮墙、末地烛和黑曜石碎块。 */
    private static void rift(B b, int layout) {
        BlockData rod = Material.END_ROD.createBlockData();
        int[][][] walls = {{{-10, 4, 6, 0}, {5, 4, 6, 0}, {-3, 12, 7, 0}, {-10, -6, 4, 0}, {7, -6, 4, 0}},
                {{-7, 0, 0, 7}, {7, 0, 0, 7}, {-12, -4, 0, 5}, {12, -4, 0, 5}},
                {{-9, 9, 5, 0}, {-9, 9, 0, 5}, {5, 9, 5, 0}, {9, 9, 0, 5}, {-10, -3, 4, 0}, {7, -3, 4, 0}}};
        for (int[] q : walls[layout]) {
            int len = Math.max(q[2], q[3]);
            for (int i = 0; i < len; i++) {
                int x = q[0] + (q[2] > 0 ? i : 0);
                int z = q[1] + (q[3] > 0 ? i : 0);
                if (!in(5, x, z) || !free(x, z)) {
                    continue;
                }
                int h = i == 0 || i == len - 1 ? 4 : 2;
                for (int y = 1; y <= h; y++) {
                    b.set(x, FLOOR + y, z, h == 4 ? Material.PURPUR_PILLAR : Material.PURPUR_BLOCK);
                }
                if (h == 4) {
                    b.set(x, FLOOR + 5, z, rod);
                }
            }
        }
        for (int i = 0; i < 8; i++) {
            int x = b.rnd.nextInt(-14, 15);
            int z = b.rnd.nextInt(-14, 15);
            if (in(5, x, z) && free(x, z)) {
                b.set(x, FLOOR, z, Material.CRYING_OBSIDIAN);
            }
        }
    }

    /** 不打怪的小房间，正中的东西右键能再打开界面。 */
    private static void quiet(B b, Room type) {
        for (int i = 0; i < 8; i++) {
            double ang = Math.PI * 2 * i / 8 + Math.PI / 8;
            int px = (int) Math.round(Math.cos(ang) * 8.5);
            int pz = (int) Math.round(Math.sin(ang) * 8.5);
            for (int y = 1; y < CEIL - FLOOR; y++) {
                b.set(px, FLOOR + y, pz, y == 3 ? Material.SHROOMLIGHT : Material.STRIPPED_SPRUCE_LOG);
            }
        }
        b.set(0, CEIL - 1, 0, Material.SHROOMLIGHT);
        for (int x = -2; x <= 2; x++) {
            for (int z = 0; z <= 4; z++) {
                b.set(x, FLOOR, z, type == Room.EVENT ? Material.CRYING_OBSIDIAN : Material.POLISHED_ANDESITE);
            }
        }
        BlockData north = Bukkit.createBlockData("minecraft:chest[facing=north]");
        switch (type) {
            case CHEST -> {
                b.set(-2, FLOOR + 1, 3, north);
                b.set(0, FLOOR + 1, 4, north);
                b.set(2, FLOOR + 1, 3, north);
            }
            case SHOP -> {
                for (int x = -2; x <= 2; x++) {
                    b.set(x, FLOOR + 1, 2, Material.BARREL);
                    b.set(x, FLOOR + 4, 3, x % 2 == 0 ? Material.RED_WOOL : Material.WHITE_WOOL);
                }
                for (int y = 1; y <= 3; y++) {
                    b.set(-3, FLOOR + y, 3, Material.SPRUCE_FENCE);
                    b.set(3, FLOOR + y, 3, Material.SPRUCE_FENCE);
                }
            }
            case CAMP -> {
                b.set(0, FLOOR + 1, 2, Material.CAMPFIRE);
                b.set(-2, FLOOR + 1, 2, Bukkit.createBlockData("minecraft:spruce_log[axis=z]"));
                b.set(2, FLOOR + 1, 2, Bukkit.createBlockData("minecraft:spruce_log[axis=z]"));
                b.set(0, FLOOR + 1, 4, Bukkit.createBlockData("minecraft:spruce_log[axis=x]"));
            }
            default -> {
                b.set(0, FLOOR + 1, 2, Material.ENCHANTING_TABLE);
                b.set(-2, FLOOR + 1, 4, Material.CHISELED_DEEPSLATE);
                b.set(2, FLOOR + 1, 4, Material.CHISELED_DEEPSLATE);
                b.set(-2, FLOOR + 2, 4, Material.SOUL_LANTERN);
                b.set(2, FLOOR + 2, 4, Material.SOUL_LANTERN);
            }
        }
    }

    private static void bossHall(B b, int s) {
        for (int x = -R; x <= R; x++) {
            for (int z = -R; z <= R; z++) {
                double d = Math.sqrt(x * x + z * z);
                if (in(s, x, z) && (Math.abs(d - 5) < 0.6 || Math.abs(d - 13) < 0.6)) {
                    b.set(x, FLOOR, z, BOSS_RING[s]);
                }
            }
        }
        for (int i = 0; i < 8; i++) {
            double ang = Math.PI * 2 * i / 8 + Math.PI / 8;
            int px = (int) Math.round(Math.cos(ang) * 15);
            int pz = (int) Math.round(Math.sin(ang) * 15);
            for (int y = 1; y < CEIL - FLOOR; y++) {
                b.set(px, FLOOR + y, pz, y == 3 ? new Material[]{LAMP[s] == Material.SOUL_LANTERN ? Material.SEA_LANTERN : LAMP[s]} : WALL[s]);
            }
        }
    }
}
