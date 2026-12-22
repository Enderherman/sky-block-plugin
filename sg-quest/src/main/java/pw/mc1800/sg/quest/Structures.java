package pw.mc1800.sg.quest;

import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.generator.structure.GeneratedStructure;
import org.bukkit.util.BoundingBox;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * 玩家站在哪些结构里，以及结构名对不对得上。
 * 雪屋、沙漠神殿、丛林神庙、女巫小屋、沉船等地表结构，存档里记的高度是生成前的占位值
 * （雪屋固定是 y 90），方块却按地形落在别的高度，所以这类只比水平范围，高度按地表估。
 */
final class Structures {

    /** 存档高度不可靠的地表结构（名字开头）。 */
    private static final String[] SURFACE = {"igloo", "desert_pyramid", "jungle_pyramid", "swamp_hut", "shipwreck",
            "ocean_ruin", "buried_treasure", "ruined_portal", "pillager_outpost", "village", "abandoned_camp"};
    private static final int SIDE = 3;
    private static final int UP = 6;
    /** 地表结构往地下算多深（雪屋地下室约 20 格）。 */
    private static final int BASEMENT = 32;
    private static final int ABOVE = 24;

    private Structures() {
    }

    static Set<String> at(Location l) {
        Set<String> out = new HashSet<>();
        World w = l.getWorld();
        if (!w.isChunkLoaded(l.getBlockX() >> 4, l.getBlockZ() >> 4)) {
            return out;
        }
        var reg = RegistryAccess.registryAccess().getRegistry(RegistryKey.STRUCTURE);
        for (GeneratedStructure gs : l.getChunk().getStructures()) {
            NamespacedKey k = reg.getKey(gs.getStructure());
            if (k != null && !out.contains(k.toString()) && inside(gs.getBoundingBox(), l, surface(k.getKey()))) {
                out.add(k.toString());
            }
        }
        return out;
    }

    private static boolean surface(String key) {
        for (String s : SURFACE) {
            if (key.startsWith(s) && !key.endsWith("_nether")) {
                return true;
            }
        }
        return false;
    }

    private static boolean inside(BoundingBox bb, Location l, boolean surface) {
        double x = l.getX(), y = l.getY(), z = l.getZ();
        if (x < bb.getMinX() - SIDE || x > bb.getMaxX() + SIDE || z < bb.getMinZ() - SIDE || z > bb.getMaxZ() + SIDE) {
            return false;
        }
        if (y >= bb.getMinY() - UP && y <= bb.getMaxY() + UP) {
            return true;
        }
        if (!surface) {
            return false;
        }
        int floor = l.getWorld().getHighestBlockYAt(l, HeightMap.OCEAN_FLOOR);
        int top = l.getWorld().getHighestBlockYAt(l, HeightMap.WORLD_SURFACE);
        return y >= floor - BASEMENT && y <= top + ABOVE;
    }

    static String norm(String k) {
        String s = k.toLowerCase(Locale.ROOT);
        s = s.contains(":") ? s : "minecraft:" + s;
        // 老配置里的错名字：海底神殿在游戏里叫 monument
        return s.equals("minecraft:ocean_monument") ? "minecraft:monument" : s;
    }

    /**
     * 要求的名字对不对得上实际的结构。同一种结构有好几个名字，算同一个：
     * village 对各种村庄、ruined_portal 对各种废弃传送门、shipwreck 对搁浅沉船、mineshaft 对恶地矿井。
     */
    static boolean same(String want, String have) {
        String a = norm(want);
        String b = norm(have);
        return a.equals(b) || b.startsWith(a + "_");
    }

    static boolean any(String want, Set<String> have) {
        for (String h : have) {
            if (same(want, h)) {
                return true;
            }
        }
        return false;
    }

    /** 同一种结构归成一个名字（算「不同种类」时用）。 */
    static String family(String key) {
        String k = norm(key);
        for (String f : new String[]{"village", "ruined_portal", "shipwreck", "mineshaft", "ocean_ruin", "abandoned_camp"}) {
            if (k.startsWith("minecraft:" + f)) {
                return "minecraft:" + f;
            }
        }
        return k;
    }

    /** 配置检查：这个名字在游戏里有没有对应的结构。 */
    static boolean known(String want) {
        var reg = RegistryAccess.registryAccess().getRegistry(RegistryKey.STRUCTURE);
        for (var s : reg) {
            NamespacedKey k = reg.getKey(s);
            if (k != null && same(want, k.toString())) {
                return true;
            }
        }
        return false;
    }
}
