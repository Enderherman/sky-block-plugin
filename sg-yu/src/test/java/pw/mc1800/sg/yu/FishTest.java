package pw.mc1800.sg.yu;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FishTest {

    private static Fish fish(String id, Fish.Rank rank, String when) {
        return new Fish(id, id, null, 10, 50, rank, when, null);
    }

    private static final List<Fish> ALL = List.of(fish("a", Fish.Rank.COMMON, ""), fish("night", Fish.Rank.COMMON, "night"),
            fish("rare", Fish.Rank.RARE, "rain"), fish("king", Fish.Rank.KING, ""));

    @Test
    void timeAndRareRules() {
        Random r = new Random(1);
        for (int i = 0; i < 200; i++) {
            assertEquals("a", Fish.pick(ALL, false, false, 0, 0, r).id());
            assertEquals("a", Fish.pick(ALL, false, false, 1, 0, r).id(), "没下雨时雨天的稀有鱼不出，退回普通鱼");
            assertEquals("rare", Fish.pick(ALL, false, true, 1, 0, r).id());
            assertEquals("king", Fish.pick(ALL, false, false, 0, 1, r).id());
        }
    }

    @Test
    void lengthStaysInRange() {
        Random r = new Random(2);
        Fish f = ALL.getFirst();
        for (int i = 0; i < 2000; i++) {
            double cm = f.roll(r, 0);
            assertTrue(cm >= 10 && cm <= 50);
            double big = f.roll(r, 0.25);
            assertTrue(big >= 12.5 && big <= 62.5);
        }
    }
}
