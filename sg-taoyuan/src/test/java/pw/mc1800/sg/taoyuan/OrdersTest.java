package pw.mc1800.sg.taoyuan;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OrdersTest {

    private static List<Dish> menu() {
        List<Dish> l = new ArrayList<>();
        for (int i = 0; i < 16; i++) {
            l.add(new Dish("d" + i, "菜" + i, null, Buffs.Kind.FARM, 3600, Map.of(), 10, i < 4 ? "SG_ShiPu" : null, List.of()));
        }
        return l;
    }

    @Test
    void sameDaySameOrdersAndAtMostOneNeedsAScroll() {
        LocalDate start = LocalDate.of(2026, 12, 25);
        for (int i = 0; i < 60; i++) {
            List<Orders.Order> o = Orders.of(start.plusDays(i), menu(), 5);
            assertEquals(o, Orders.of(start.plusDays(i), menu(), 5));
            assertEquals(5, o.size());
            assertEquals(5, o.stream().map(x -> x.dish().id()).distinct().count());
            assertTrue(o.stream().filter(x -> x.dish().scroll() != null).count() <= 1);
        }
        assertTrue(!Orders.of(start, menu(), 5).equals(Orders.of(start.plusDays(1), menu(), 5)));
    }

    @Test
    void weekStartsOnMonday() {
        assertEquals("2026-12-21", Orders.week(LocalDate.of(2026, 12, 27)));
        assertEquals("2026-12-28", Orders.week(LocalDate.of(2026, 12, 28)));
    }
}
