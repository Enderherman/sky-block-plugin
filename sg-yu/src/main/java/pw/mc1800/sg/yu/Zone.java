package pw.mc1800.sg.yu;

import org.bukkit.Material;

import java.util.List;

/** 一种水域：加成和里面的鱼。数值是给满时的，别的世界按 factor 打折。 */
record Zone(String id, String name, Material icon, double faster, double twin, double xp, double longer,
            double mineral, double gem, List<String> text, List<Fish> fish) {

    /**
     * 鱼钩落在哪种水域。地下看不到天、又在 caveY 以下的算溶洞；其余按群系名分，沼泽最先（红树林的名字里也有 grove），雪地比大海优先（冻洋算雪地），认不出的算河流湖泊。
     */
    static String of(String biome, int y, int skyLight, int caveY) {
        if (y < caveY && skyLight == 0) {
            return "dong";
        }
        if (has(biome, "swamp", "jungle")) {
            return "zhao";
        }
        if (has(biome, "snow", "frozen", "ice_", "grove", "jagged") && !biome.contains("cherry")) {
            return "xue";
        }
        if (has(biome, "ocean", "beach", "shore")) {
            return "hai";
        }
        return "he";
    }

    private static boolean has(String s, String... keys) {
        for (String k : keys) {
            if (s.contains(k)) {
                return true;
            }
        }
        return false;
    }
}
