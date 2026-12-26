package pw.mc1800.sg.choujiang;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OddsTest {

    private static final Odds ODDS = new Odds(0.01, 0.12, 90, 80, 2);
    private static final List<String> BLOCKS = List.of("a", "b");

    @Test
    void ninetiethIsAlwaysJackpot() {
        for (int i = 0; i < 1000; i++) {
            assertEquals(Odds.Tier.JACKPOT, ODDS.draw(new Random(i), 89, List.of("c"), BLOCKS).tier());
        }
    }

    @Test
    void averageAndShare() {
        Random r = new Random(1);
        int draws = 0;
        int jackpots = 0;
        int since = 0;
        int pityHits = 0;
        int cosmetics = 0;
        while (jackpots < 20000) {
            draws++;
            Odds.Tier t = ODDS.draw(r, since, List.of("c"), BLOCKS).tier();
            if (t == Odds.Tier.JACKPOT) {
                jackpots++;
                pityHits += since == 89 ? 1 : 0;
                since = 0;
            } else {
                since++;
                assertTrue(since < 90);
                cosmetics += t == Odds.Tier.COSMETIC ? 1 : 0;
            }
        }
        assertEquals(59.3, (double) draws / jackpots, 0.6);          // (1 - 0.99^80) / 0.01 + 0.99^80 * (1 - 0.98^10) / 0.02
        assertEquals(0.373, (double) pityHits / jackpots, 0.02);     // 0.99^80 * 0.98^9
        assertEquals(0.12, (double) cosmetics / draws, 0.01);
    }

    @Test
    void doublesAfterEighty() {
        assertEquals(0.01, ODDS.jackpotNow(79), 1e-9);   // 第 80 次
        assertEquals(0.02, ODDS.jackpotNow(80), 1e-9);   // 第 81 次
        assertEquals(0.02, ODDS.jackpotNow(88), 1e-9);
        assertEquals(1, ODDS.jackpotNow(89), 1e-9);      // 第 90 次
        Random r = new Random(3);
        int hits = 0;
        for (int i = 0; i < 200000; i++) {
            hits += ODDS.draw(r, 80, List.of("c"), BLOCKS).tier() == Odds.Tier.JACKPOT ? 1 : 0;
        }
        assertEquals(0.02, hits / 200000.0, 0.002);
    }

    @Test
    void noCosmeticsLeftMeansBlocks() {
        Random r = new Random(2);
        for (int i = 0; i < 10000; i++) {
            assertTrue(ODDS.draw(r, 0, List.of(), BLOCKS).tier() != Odds.Tier.COSMETIC);
        }
    }
}
