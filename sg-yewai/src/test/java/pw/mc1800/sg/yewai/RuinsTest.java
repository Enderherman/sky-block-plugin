package pw.mc1800.sg.yewai;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RuinsTest {

    @Test
    void 八个方向() {
        assertEquals("北方约 30 格，往下约 20 格", Ruins.where(0, -20, -30));
        assertEquals("东北方约 30 格", Ruins.where(21, 0, -21));
        assertEquals("东方约 30 格", Ruins.where(30, 3, 0));
        assertEquals("东南方约 30 格", Ruins.where(21, 0, 21));
        assertEquals("南方约 30 格", Ruins.where(0, 0, 30));
        assertEquals("西南方约 30 格", Ruins.where(-21, 0, 21));
        assertEquals("西方约 30 格", Ruins.where(-30, 0, 0));
        assertEquals("西北方约 30 格，往上约 10 格", Ruins.where(-21, 12, -21));
    }

    @Test
    void 就在脚下() {
        assertEquals("就在你脚下，往下约 40 格", Ruins.where(2, -38, 1));
        assertEquals("就在你旁边", Ruins.where(2, 1, 1));
    }
}
