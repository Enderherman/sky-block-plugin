package pw.mc1800.sg.taoyuan;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** 食肆每天的订单：只由日期决定，全服相同，重启不变。 */
final class Orders {

    record Order(Dish dish, int amount) {
    }

    private Orders() {
    }

    static List<Order> of(LocalDate day, List<Dish> dishes, int count) {
        Random r = new Random(day.toEpochDay() * 7919 + 1225);
        List<Dish> common = new ArrayList<>(dishes.stream().filter(d -> d.scroll() == null).toList());
        List<Dish> rare = new ArrayList<>(dishes.stream().filter(d -> d.scroll() != null).toList());
        Collections.shuffle(common, r);
        Collections.shuffle(rare, r);
        List<Order> out = new ArrayList<>();
        for (Dish d : common) {
            if (out.size() < count - (rare.isEmpty() ? 0 : 1)) {
                out.add(new Order(d, 2 + r.nextInt(3)));
            }
        }
        if (!rare.isEmpty() && out.size() < count) {
            out.add(new Order(rare.getFirst(), 1 + r.nextInt(2))); // 每天最多一张要高级菜
        }
        return out;
    }

    /** 这一周从哪天算起（周一）。 */
    static String week(LocalDate day) {
        return day.with(java.time.temporal.TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).toString();
    }
}
