package pw.mc1800.sg.guild;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GuildWeeklyTest {

    private static ZonedDateTime at(int day, int hour, int minute) {
        return ZonedDateTime.of(2026, 12, day, hour, minute, 0, 0, ZoneId.of("Asia/Shanghai"));
    }

    @Test
    void 周一四点换周() {
        assertEquals(LocalDate.of(2026, 12, 21), GuildWeekly.weekOf(at(23, 14, 0), 4));
        assertEquals(LocalDate.of(2026, 12, 21), GuildWeekly.weekOf(at(28, 3, 59), 4));
        assertEquals(LocalDate.of(2026, 12, 28), GuildWeekly.weekOf(at(28, 4, 0), 4));
    }

    @Test
    void 版本比较() {
        assertTrue(GuildWeekly.atLeast("1.10.0", "1.9.0"));
        assertTrue(GuildWeekly.atLeast("1.5", "1.5.0"));
        assertFalse(GuildWeekly.atLeast("1.4.9", "1.5.0"));
        assertTrue(GuildWeekly.atLeast("1.5.0-SNAPSHOT", "1.5.0"));
        assertTrue(GuildWeekly.atLeast("1.0", ""));
    }

    @Test
    void 对抗分取前三人平均且至少按两人算() {
        assertEquals(0, GuildWeekly.average(List.of()));
        assertEquals(50, GuildWeekly.average(List.of(100.0)));
        assertEquals(100, GuildWeekly.average(List.of(100.0, 100.0)));
        assertEquals(200, GuildWeekly.average(List.of(300.0, 200.0, 100.0, 1.0, 1.0)));
    }
}
