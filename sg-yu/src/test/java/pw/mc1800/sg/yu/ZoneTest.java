package pw.mc1800.sg.yu;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ZoneTest {

    @Test
    void biomeDecidesTheWater() {
        assertEquals("he", Zone.of("river", 62, 15, 50));
        assertEquals("he", Zone.of("plains", 62, 15, 50));
        assertEquals("he", Zone.of("cherry_grove", 100, 15, 50));
        assertEquals("hai", Zone.of("deep_ocean", 62, 15, 50));
        assertEquals("hai", Zone.of("beach", 62, 15, 50));
        assertEquals("zhao", Zone.of("mangrove_swamp", 62, 15, 50));
        assertEquals("zhao", Zone.of("bamboo_jungle", 62, 15, 50));
        assertEquals("xue", Zone.of("frozen_ocean", 62, 15, 50));
        assertEquals("xue", Zone.of("frozen_river", 62, 15, 50));
        assertEquals("xue", Zone.of("ice_spikes", 62, 15, 50));
    }

    @Test
    void caveNeedsBothDepthAndNoSky() {
        assertEquals("dong", Zone.of("lush_caves", 10, 0, 50));
        assertEquals("he", Zone.of("plains", 62, 0, 50));
        assertEquals("hai", Zone.of("deep_ocean", 35, 3, 50));
    }
}
