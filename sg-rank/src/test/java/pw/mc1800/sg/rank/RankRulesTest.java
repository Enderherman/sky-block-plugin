package pw.mc1800.sg.rank;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class RankRulesTest {

    private static final List<RankLevel> LEVELS = List.of(
            new RankLevel(1, "列兵", 0, ""),
            new RankLevel(2, "上等兵", 50, ""),
            new RankLevel(3, "下士", 150, ""),
            new RankLevel(6, "少尉", 1000, ""));

    private final RankRules rules = new RankRules(LEVELS, 10, 3, false, 300, 5);
    private final LocalDate today = LocalDate.of(2026, 12, 2);

    @Test
    void levelForExp() {
        assertEquals(1, rules.levelFor(0).id());
        assertEquals(1, rules.levelFor(49).id());
        assertEquals(2, rules.levelFor(50).id());
        assertEquals(6, rules.levelFor(99999).id());
    }

    @Test
    void normalKillGivesTen() {
        RankRules.Gain g = rules.gain(0, null, today, 1, 1);
        assertEquals(10, g.exp());
        assertEquals(10, g.dailyExp());
        assertNull(g.reason());
    }

    @Test
    void dailyCapStopsAndResetsNextDay() {
        RankRules.Gain capped = rules.gain(300, today, today, 1, 1);
        assertEquals(0, capped.exp());
        assertEquals("daily_cap", capped.reason());
        RankRules.Gain partial = rules.gain(295, today, today, 1, 1);
        assertEquals(5, partial.exp());
        RankRules.Gain nextDay = rules.gain(300, today.minusDays(1), today, 1, 1);
        assertEquals(10, nextDay.exp());
    }

    @Test
    void bigLevelGapHalves() {
        assertEquals(5, rules.gain(0, null, today, 6, 1).exp());
        assertEquals(10, rules.gain(0, null, today, 5, 1).exp());
    }

    @Test
    void deathNeverDemotes() {
        assertEquals(97, rules.expAfterDeath(100));
        assertEquals(50, rules.expAfterDeath(51));
        assertEquals(0, rules.expAfterDeath(2));
        RankRules demote = new RankRules(LEVELS, 10, 3, true, 300, 5);
        assertEquals(48, demote.expAfterDeath(51));
    }
}
