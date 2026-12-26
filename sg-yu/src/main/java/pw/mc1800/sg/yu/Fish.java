package pw.mc1800.sg.yu;

import org.bukkit.Material;

import java.util.List;
import java.util.random.RandomGenerator;

/** 一种鱼。look 是原版鱼；item 是稀有鱼的 MythicMobs 物品名，普通鱼没有。when：空 = 随时，night 只在晚上，rain 只在下雨。 */
record Fish(String id, String name, Material look, double min, double max, Rank rank, String when, String item) {

    enum Rank {
        COMMON("&f普通"), RARE("&b稀有"), KING("&6&l鱼王");

        final String label;

        Rank(String label) {
            this.label = label;
        }
    }

    boolean now(boolean night, boolean rain) {
        return when.isEmpty() || when.equals("night") && night || when.equals("rain") && rain;
    }

    String hint() {
        return when.equals("night") ? "只在晚上" : when.equals("rain") ? "只在下雨" : "随时";
    }

    /** 长度，大个的少。longer 是雪地的加成。厘米，保留一位小数。 */
    double roll(RandomGenerator r, double longer) {
        double v = (min + (max - min) * Math.pow(r.nextDouble(), 2.2)) * (1 + longer);
        return Math.max(0.1, Math.round(v * 10) / 10.0);
    }

    /** 先抽是不是鱼王、稀有鱼，再在这一档现在能钓到的鱼里平均抽；那一档现在没有就退回普通鱼。 */
    static Fish pick(List<Fish> all, boolean night, boolean rain, double rare, double king, RandomGenerator r) {
        double d = r.nextDouble();
        Rank want = d < king ? Rank.KING : d < king + rare ? Rank.RARE : Rank.COMMON;
        List<Fish> can = all.stream().filter(f -> f.rank == want && f.now(night, rain)).toList();
        if (can.isEmpty()) {
            can = all.stream().filter(f -> f.rank == Rank.COMMON && f.now(night, rain)).toList();
        }
        return can.isEmpty() ? null : can.get(r.nextInt(can.size()));
    }
}
