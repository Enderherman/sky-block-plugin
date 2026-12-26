package pw.mc1800.sg.choujiang;

import java.util.List;
import java.util.random.RandomGenerator;

/** 一次抽奖出哪一档、哪一样。只管概率，不碰玩家和存档，好测。 */
record Odds(double jackpot, double cosmetic, int pity) {

    enum Tier {JACKPOT, COSMETIC, BLOCK}

    /** picked 在头奖时是空的，头奖给什么由外面按玩家已有的定。 */
    record Drawn(Tier tier, String picked) {
    }

    /** since：上次头奖以后已经抽了几次。left：这一期还没拿到的外观。 */
    Drawn draw(RandomGenerator r, int since, List<String> left, List<String> blocks) {
        double x = r.nextDouble();
        if (since + 1 >= pity || x < jackpot) {
            return new Drawn(Tier.JACKPOT, null);
        }
        if (!left.isEmpty() && x < jackpot + cosmetic) {
            return new Drawn(Tier.COSMETIC, left.get(r.nextInt(left.size())));
        }
        return new Drawn(Tier.BLOCK, blocks.get(r.nextInt(blocks.size())));
    }

    /** 下一次抽到头奖的概率。 */
    double jackpotNow(int since) {
        return since + 1 >= pity ? 1 : jackpot;
    }
}
