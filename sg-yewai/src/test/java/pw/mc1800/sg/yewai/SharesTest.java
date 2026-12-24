package pw.mc1800.sg.yewai;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SharesTest {

    @Test
    void 总数不多不少而且接近占比() {
        Random rnd = new Random(1);
        Map<String, Double> w = Map.of("老手", 800.0, "中等", 170.0, "新人", 30.0);
        for (int n = 1; n <= 40; n++) {
            Map<String, Integer> got = Shares.split(n, w, rnd);
            assertEquals(n, got.values().stream().mapToInt(Integer::intValue).sum());
            assertTrue(Math.abs(got.getOrDefault("老手", 0) - n * 0.8) < 1.0001);
        }
    }

    @Test
    void 只有一件时按占比抽() {
        Random rnd = new Random(2);
        int vet = 0;
        for (int i = 0; i < 10_000; i++) {
            vet += Shares.split(1, Map.of("老手", 90.0, "新人", 10.0), rnd).getOrDefault("老手", 0);
        }
        assertTrue(vet > 8_800 && vet < 9_200, "老手抽到 " + vet);
    }

    @Test
    void 一个人全拿() {
        assertEquals(Map.of("独狼", 7), Shares.split(7, Map.of("独狼", 5.0), new Random(3)));
    }
}
