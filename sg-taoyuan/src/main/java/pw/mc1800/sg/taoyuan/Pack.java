package pw.mc1800.sg.taoyuan;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** 一个收集包：要哪些东西、交了多少、每个人出了几成力。 */
final class Pack {

    final String id;
    final String name;
    final String icon;
    /** 物品（原版材质名，或 mm:MythicMobs 物品名）→ 要多少 */
    final Map<String, Integer> need;
    final Map<String, Integer> have = new HashMap<>();
    final Map<UUID, Double> credit = new HashMap<>();

    Pack(String id, String name, String icon, Map<String, Integer> need) {
        this.id = id;
        this.name = name;
        this.icon = icon;
        this.need = new LinkedHashMap<>(need);
    }

    int left(String item) {
        return Math.max(0, need.getOrDefault(item, 0) - have.getOrDefault(item, 0));
    }

    boolean done() {
        return need.keySet().stream().allMatch(k -> left(k) == 0);
    }

    /** 每种东西占的分量一样，圆石多不会把别的压下去。 */
    double progress() {
        double sum = 0;
        for (var e : need.entrySet()) {
            sum += Math.min(1, have.getOrDefault(e.getKey(), 0) / (double) e.getValue());
        }
        return sum / need.size();
    }

    /** 记一笔，返回真正收下的数量。 */
    int add(UUID who, String item, int amount) {
        int take = Math.min(amount, left(item));
        if (take > 0) {
            have.merge(item, take, Integer::sum);
            credit.merge(who, take / (double) need.get(item) / need.size(), Double::sum);
        }
        return take;
    }

    /** 发奖用的功劳：一个人最多算 cap。 */
    double share(UUID who, double cap) {
        return Math.min(cap, credit.getOrDefault(who, 0.0));
    }

    UUID top() {
        return credit.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null);
    }
}
