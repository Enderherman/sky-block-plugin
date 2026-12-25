package pw.mc1800.sg.taoyuan;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** 食肆每天的订单：只由日期决定，全服相同，重启不变。 */
final class Orders {

    /** need：物品名（dish:菜 或 brew:酒）到份数；value：这些东西的材料一共值多少；theme：是不是当月主题那张。 */
    record Order(Map<String, Integer> need, long value, boolean theme) {
    }

    private Orders() {
    }

    /** drinks 是酒坊开了以后才有的，没开传空表：每两天有一张换成要酒的。 */
    static List<Order> of(LocalDate day, List<Dish> dishes, List<Drink> drinks, int count) {
        Random r = new Random(day.toEpochDay() * 7919 + 1225);
        List<Dish> common = new ArrayList<>(dishes.stream().filter(d -> d.scroll() == null).toList());
        List<Dish> rare = new ArrayList<>(dishes.stream().filter(d -> d.scroll() != null).toList());
        Collections.shuffle(common, r);
        Collections.shuffle(rare, r);
        List<Order> out = new ArrayList<>();
        for (Dish d : common) {
            if (out.size() < count - (rare.isEmpty() ? 0 : 1)) {
                out.add(dish(d, 2 + r.nextInt(3)));
            }
        }
        if (!rare.isEmpty() && out.size() < count) {
            out.add(dish(rare.getFirst(), 1 + r.nextInt(2))); // 每天最多一张要高级菜
        }
        if (!drinks.isEmpty() && !out.isEmpty() && day.toEpochDay() % 2 == 0) {
            Drink d = drinks.get(r.nextInt(drinks.size()));
            out.set(0, new Order(Map.of("brew:" + d.id(), 1), d.value(), false));
        }
        return out;
    }

    private static Order dish(Dish d, int n) {
        return new Order(Map.of("dish:" + d.id(), n), d.value() * n, false);
    }

    /** 当月主题订单：从主题菜里按天轮着来；feast 是年夜饭，酒坊开了就再配一壶酒。 */
    static Order theme(LocalDate day, List<Dish> dishes, List<Drink> drinks, boolean feast) {
        int i = (int) (day.toEpochDay() % dishes.size());
        Dish d = dishes.get(i);
        Map<String, Integer> need = new LinkedHashMap<>();
        need.put("dish:" + d.id(), feast ? 1 : 2);
        long value = d.value() * (feast ? 1 : 2);
        if (feast && !drinks.isEmpty()) {
            Drink w = drinks.get((int) (day.toEpochDay() % drinks.size()));
            need.put("brew:" + w.id(), 1);
            value += w.value();
        }
        return new Order(need, value, true);
    }

    /** 这一周从哪天算起（周一）。 */
    static String week(LocalDate day) {
        return day.with(java.time.temporal.TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).toString();
    }
}
