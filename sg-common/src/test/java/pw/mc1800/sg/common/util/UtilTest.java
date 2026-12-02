package pw.mc1800.sg.common.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UtilTest {

    @Test
    void durations() {
        assertEquals(3_000, Durations.toMillis("3s", 0));
        assertEquals(600_000, Durations.toMillis("10m", 0));
        assertEquals(7 * 86_400_000L, Durations.toMillis("7d", 0));
        assertEquals(5_000, Durations.toMillis("5", 0));
        assertEquals(42, Durations.toMillis("oops", 42));
        assertEquals(42, Durations.toMillis(null, 42));
    }

    @Test
    void scaled() {
        Scaled s = new Scaled(12, 1);
        assertEquals(12, s.at(0));
        assertEquals(22, s.at(10));
    }

    @Test
    void versionCompare() {
        assertTrue(VersionCheck.compare("26.3", "26.1.2") > 0);
        assertTrue(VersionCheck.compare("26.1.2", "26.1.2") == 0);
        assertTrue(VersionCheck.compare("26.1", "26.1.2") < 0);
    }
}
