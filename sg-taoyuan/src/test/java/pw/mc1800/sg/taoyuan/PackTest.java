package pw.mc1800.sg.taoyuan;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PackTest {

    @Test
    void sharesCountEachItemEquallyAndStopWhenFull() {
        Map<String, Integer> need = new LinkedHashMap<>();
        need.put("COBBLESTONE", 60000);
        need.put("STONE_BRICKS", 3000);
        Pack p = new Pack("shiliao", "石料", "STONE", need);
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();

        assertEquals(60000, p.add(a, "COBBLESTONE", 70000), "多出来的不收");
        assertEquals(0, p.add(b, "COBBLESTONE", 64));
        assertEquals(0, p.add(b, "DIRT", 64), "没要的不收");
        assertEquals(0.5, p.progress(), 1e-9);
        assertFalse(p.done());

        p.add(b, "STONE_BRICKS", 600);
        p.add(a, "STONE_BRICKS", 2400);
        assertTrue(p.done());
        assertEquals(0.9, p.credit.get(a), 1e-9);
        assertEquals(0.1, p.share(b, 0.4), 1e-9);
        assertEquals(0.4, p.share(a, 0.4), 1e-9, "发奖最多算四成");
        assertEquals(a, p.top());
    }
}
