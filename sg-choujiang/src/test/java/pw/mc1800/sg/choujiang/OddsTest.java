package pw.mc1800.sg.choujiang;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OddsTest {

    private static final Odds ODDS = new Odds(0.01, 0.12, 50);
    private static final List<String> BLOCKS = List.of("a", "b");

    @Test
    void fiftiethIsAlwaysJackpot() {
        for (int i = 0; i < 1000; i++) {
            assertEquals(Odds.Tier.JACKPOT, ODDS.draw(new Random(i), 49, List.of("c"), BLOCKS).tier());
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
                pityHits += since == 49 ? 1 : 0;
                since = 0;
            } else {
                since++;
                assertTrue(since < 50);
                cosmetics += t == Odds.Tier.COSMETIC ? 1 : 0;
            }
        }
        assertEquals(39.5, (double) draws / jackpots, 0.5);          // (1 - 0.99^50) / 0.01
        assertEquals(0.611, (double) pityHits / jackpots, 0.02);     // 0.99^49
        assertEquals(0.12, (double) cosmetics / draws, 0.01);
    }

    @Test
    void noCosmeticsLeftMeansBlocks() {
        Random r = new Random(2);
        for (int i = 0; i < 10000; i++) {
            assertTrue(ODDS.draw(r, 0, List.of(), BLOCKS).tier() != Odds.Tier.COSMETIC);
        }
    }
}
