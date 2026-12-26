package pw.mc1800.sg.taoyuan;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OrdersTest {

    private static final List<String> RARE = List.of("dish:d0", "dish:d1", "dish:d2", "dish:d3");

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
            List<Orders.Order> o = Orders.of(start.plusDays(i), menu(), List.of(), 5);
            assertEquals(o, Orders.of(start.plusDays(i), menu(), List.of(), 5));
            assertEquals(5, o.size());
            assertEquals(5, o.stream().map(x -> x.need().keySet()).distinct().count());
            assertTrue(o.stream().filter(x -> x.need().keySet().stream().anyMatch(k -> RARE.contains(k))).count() <= 1);
        }
        assertTrue(!Orders.of(start, menu(), List.of(), 5).equals(Orders.of(start.plusDays(1), menu(), List.of(), 5)));
    }

    @Test
    void drinksOnlyEveryOtherDayAndFeastPairsADrink() {
        List<Drink> drinks = List.of(new Drink("mijiu", "米酒", null, Buffs.Kind.FARM, 1800, 20, List.of()));
        LocalDate day = LocalDate.of(2027, 2, 1);
        long withDrink = java.util.stream.IntStream.range(0, 10)
                .filter(i -> Orders.of(day.plusDays(i), menu(), drinks, 5).stream().anyMatch(o -> o.need().containsKey("brew:mijiu"))).count();
        assertEquals(5, withDrink);
        assertEquals(2, Orders.theme(day, menu(), drinks, true).need().size());
        assertEquals(1, Orders.theme(day, menu(), List.of(), true).need().size());
        assertTrue(Orders.theme(day, menu(), drinks, false).theme());
    }

    @Test
    void weekStartsOnMonday() {
        assertEquals("2026-12-21", Orders.week(LocalDate.of(2026, 12, 27)));
        assertEquals("2026-12-28", Orders.week(LocalDate.of(2026, 12, 28)));
    }
}
