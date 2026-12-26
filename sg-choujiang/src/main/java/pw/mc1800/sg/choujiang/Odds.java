package pw.mc1800.sg.choujiang;

import java.util.List;
import java.util.random.RandomGenerator;

/** 一次抽奖出哪一档、哪一样。只管概率，不碰玩家和存档，好测。 */
record Odds(double jackpot, double cosmetic, int pity, int riseAfter, double riseTimes) {

    enum Tier {JACKPOT, COSMETIC, BLOCK}

    /** picked 在头奖时是空的，头奖给什么由外面按玩家已有的定。 */
    record Drawn(Tier tier, String picked) {
    }

    /** since：上次头奖以后已经抽了几次。left：这一期还没拿到的外观。 */
    Drawn draw(RandomGenerator r, int since, List<String> left, List<String> blocks) {
        double x = r.nextDouble();
        double top = jackpotNow(since);
        if (x < top) {
            return new Drawn(Tier.JACKPOT, null);
        }
        if (!left.isEmpty() && x < top + cosmetic) {
            return new Drawn(Tier.COSMETIC, left.get(r.nextInt(left.size())));
        }
        return new Drawn(Tier.BLOCK, blocks.get(r.nextInt(blocks.size())));
    }

    /** 下一次抽到头奖的概率：前 riseAfter 次照常，之后乘 riseTimes，第 pity 次必出。 */
    double jackpotNow(int since) {
        return since + 1 >= pity ? 1 : since >= riseAfter ? jackpot * riseTimes : jackpot;
    }
}
