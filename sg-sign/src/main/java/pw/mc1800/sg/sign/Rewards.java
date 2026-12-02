package pw.mc1800.sg.sign;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.logging.Logger;

/** 签到奖励表：每天按公式算，加上里程碑额外奖励。 */
record Rewards(int maxStreak, Formula money, Formula exp, Map<Material, Formula> items,
               TreeMap<Integer, Milestone> milestones, int afterEvery, Milestone afterMax) {

    /** d &lt; from 不给；否则 base + ((d - from) / every) * step，max &gt; 0 时封顶。 */
    record Formula(int from, int base, int every, int step, int max) {
        static final Formula NONE = new Formula(Integer.MAX_VALUE, 0, 1, 0, 0);

        int at(int day) {
            if (day < from) {
                return 0;
            }
            long v = base + (long) ((day - from) / Math.max(1, every)) * step;
            if (max > 0) {
                v = Math.min(v, max);
            }
            return (int) Math.max(0, Math.min(Integer.MAX_VALUE, v));
        }

        static Formula of(ConfigurationSection c) {
            if (c == null) {
                return NONE;
            }
            return new Formula(c.getInt("from", 1), c.getInt("base", 0), c.getInt("every", 1),
                    c.getInt("step", 0), c.getInt("max", 0));
        }

        static Formula of(Map<?, ?> m) {
            return new Formula(num(m, "from", 1), num(m, "base", 0), num(m, "every", 1), num(m, "step", 0), num(m, "max", 0));
        }

        private static int num(Map<?, ?> m, String k, int def) {
            Object o = m.get(k);
            return o instanceof Number n ? n.intValue() : def;
        }
    }

    record Milestone(int money, int exp, Map<Material, Integer> items, boolean broadcast) {
    }

    /** 某一天的奖励（已合并好的结果）。 */
    record Bundle(int money, int exp, Map<Material, Integer> items) {
        boolean isEmpty() {
            return money <= 0 && exp <= 0 && items.isEmpty();
        }
    }

    int cap(int streak) {
        return Math.max(1, Math.min(streak, maxStreak));
    }

    Bundle daily(int streak) {
        int d = cap(streak);
        Map<Material, Integer> it = new LinkedHashMap<>();
        items.forEach((m, f) -> {
            int n = f.at(d);
            if (n > 0) {
                it.put(m, n);
            }
        });
        return new Bundle(money.at(d), exp.at(d), it);
    }

    /** 连续天数正好到某个里程碑时的额外奖励，没有就返回 null。 */
    Milestone milestone(int streak) {
        return milestones.get(streak);
    }

    /** 额外奖励：先看 milestones；连续超过 max-streak 后，每满 after-max.every 天发 after-max。 */
    Milestone extra(int streak) {
        Milestone m = milestones.get(streak);
        if (m != null) {
            return m;
        }
        if (afterMax != null && afterEvery > 0 && streak > maxStreak && (streak - maxStreak) % afterEvery == 0) {
            return afterMax;
        }
        return null;
    }

    static Rewards load(ConfigurationSection root, Logger log) {
        int maxStreak = Math.max(1, root.getInt("max-streak", 30));
        ConfigurationSection r = root.getConfigurationSection("rewards");
        Formula money = Formula.NONE;
        Formula exp = Formula.NONE;
        Map<Material, Formula> items = new LinkedHashMap<>();
        if (r != null) {
            money = Formula.of(r.getConfigurationSection("money"));
            exp = Formula.of(r.getConfigurationSection("exp"));
            for (Map<?, ?> m : r.getMapList("items")) {
                Material mat = material(m.get("material"), log);
                if (mat != null) {
                    items.put(mat, Formula.of(m));
                }
            }
        }
        TreeMap<Integer, Milestone> ms = new TreeMap<>();
        ConfigurationSection mc = root.getConfigurationSection("milestones");
        if (mc != null) {
            for (String k : mc.getKeys(false)) {
                int day;
                try {
                    day = Integer.parseInt(k.trim());
                } catch (NumberFormatException e) {
                    log.warning("milestones 的键要是数字：" + k);
                    continue;
                }
                ConfigurationSection c = mc.getConfigurationSection(k);
                if (c == null) {
                    continue;
                }
                ms.put(day, milestone(c, log));
            }
        }
        ConfigurationSection am = root.getConfigurationSection("after-max");
        int afterEvery = am == null ? 0 : am.getInt("every", 0);
        Milestone after = am == null ? null : milestone(am, log);
        return new Rewards(maxStreak, money, exp, items, ms, afterEvery, after);
    }

    private static Milestone milestone(ConfigurationSection c, Logger log) {
        Map<Material, Integer> it = new LinkedHashMap<>();
        ConfigurationSection ic = c.getConfigurationSection("items");
        if (ic != null) {
            for (String mk : ic.getKeys(false)) {
                Material mat = material(mk, log);
                int n = ic.getInt(mk, 0);
                if (mat != null && n > 0) {
                    it.put(mat, n);
                }
            }
        }
        return new Milestone(c.getInt("money", 0), c.getInt("exp", 0), it, c.getBoolean("broadcast", false));
    }

    private static Material material(Object o, Logger log) {
        if (o == null) {
            return null;
        }
        Material m = Material.matchMaterial(o.toString());
        if (m == null || !m.isItem() || m.isAir()) {
            log.warning("不认识的物品：" + o);
            return null;
        }
        return m;
    }
}
