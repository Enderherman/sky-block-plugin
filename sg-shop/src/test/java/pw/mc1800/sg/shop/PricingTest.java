package pw.mc1800.sg.shop;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PricingTest {

    private final Pricing p = new Pricing(List.of(
            new Pricing.Tier(1, 1.0), new Pricing.Tier(3, 0.6),
            new Pricing.Tier(8, 0.4), new Pricing.Tier(Double.POSITIVE_INFINITY, 0.2)));

    // 小麦：6 金币/组，N = 20 组。按组算（unitPrice = 6，quota = 20）。
    @Test
    void wheatExampleFromDesign() {
        assertEquals(120, p.value(0, 20, 20, 6), 1e-9);
        assertEquals(264, p.value(0, 60, 20, 6), 1e-9);
        assertEquals(504, p.value(0, 160, 20, 6), 1e-9);
        assertEquals(624, p.value(0, 260, 20, 6), 1e-9);
    }

    @Test
    void continuesFromFatigue() {
        // 先卖 30 组再卖 30 组 = 一次卖 60 组
        double a = p.value(0, 30, 20, 6);
        double b = p.value(30, 30, 20, 6);
        assertEquals(p.value(0, 60, 20, 6), a + b, 1e-9);
    }

    @Test
    void factorAndNoDecay() {
        assertEquals(1.0, p.factorAt(19.9, 20));
        assertEquals(0.6, p.factorAt(20, 20));
        assertEquals(0.2, p.factorAt(1000, 20));
        assertEquals(50, p.value(999, 10, 0, 5), 1e-9);
    }

    @Test
    void recovery() {
        // 24 小时恢复一个 N
        assertEquals(10, Pricing.recover(20, 20, 12 * 3_600_000L, 24), 1e-9);
        assertEquals(0, Pricing.recover(5, 20, 24 * 3_600_000L, 24), 1e-9);
    }

    @Test
    void dynamicClamp() {
        assertEquals(1.5, Pricing.dynamic(100, 0, 0.5, 1.5));
        assertEquals(1.0, Pricing.dynamic(100, 100, 0.5, 1.5), 1e-9);
        assertEquals(0.5, Pricing.dynamic(100, 10_000, 0.5, 1.5));
    }
}
