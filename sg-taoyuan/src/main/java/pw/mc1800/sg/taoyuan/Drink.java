package pw.mc1800.sg.taoyuan;

import org.bukkit.Material;

import java.util.List;

/** 酒坊的一种酒或茶。id 和 TheBrewingProject 里的配方名一样；seconds 是酿得最好时管多久，差的打折；steps 是酒单上写的做法。 */
record Drink(String id, String name, Material look, Buffs.Kind kind, int seconds, long value, List<String> steps) implements Meal {

    /** 分数 0~1。三档：刚能喝一半，好的四分之三，最好的全时长。 */
    int secondsFor(double score) {
        return score >= 0.8 ? seconds : score >= 0.6 ? seconds * 3 / 4 : seconds / 2;
    }
}
