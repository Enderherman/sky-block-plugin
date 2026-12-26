package pw.mc1800.sg.choujiang;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 奖池：全部奖品和每一期放什么。 */
record Pool(Map<String, Prize> prizes, List<Period> periods, Odds odds, Duration length) {

    record Period(String name, List<String> jackpot, List<String> spare, List<String> cosmetic, List<String> block) {
    }

    static Pool read(FileConfiguration c) {
        Map<String, Prize> prizes = new LinkedHashMap<>();
        ConfigurationSection all = c.getConfigurationSection("prizes");
        for (String id : all.getKeys(false)) {
            prizes.put(id, Prize.read(id, all.getConfigurationSection(id)));
        }
        List<Period> periods = new ArrayList<>();
        for (Map<?, ?> m : c.getMapList("periods")) {
            Period p = new Period(String.valueOf(m.get("name")), ids(m, "jackpot", prizes, true), ids(m, "spare", prizes, true),
                    ids(m, "cosmetic", prizes, true), ids(m, "block", prizes, false));
            if (p.jackpot().isEmpty() || p.block().isEmpty()) {
                throw new IllegalArgumentException(p.name() + " 没有头奖或方块");
            }
            periods.add(p);
        }
        if (periods.isEmpty()) {
            throw new IllegalArgumentException("一期都没写");
        }
        double jackpot = c.getDouble("jackpot-percent") / 100;
        double cosmetic = c.getDouble("cosmetic-percent") / 100;
        int pity = c.getInt("pity");
        long days = c.getLong("period-days");
        int riseAfter = c.getInt("rise-after", pity);
        double riseTimes = c.getDouble("rise-times", 1);
        if (jackpot <= 0 || cosmetic < 0 || riseAfter < 0 || riseTimes < 1 || jackpot * riseTimes + cosmetic > 1 || pity < 1 || days < 1 || c.getInt("price") < 1) {
            throw new IllegalArgumentException("概率、保底、天数或价格不对");
        }
        return new Pool(prizes, periods, new Odds(jackpot, cosmetic, pity, riseAfter, riseTimes), Duration.ofDays(days));
    }

    private static List<String> ids(Map<?, ?> m, String key, Map<String, Prize> prizes, boolean once) {
        List<String> out = new ArrayList<>();
        for (Object o : m.get(key) instanceof List<?> l ? l : List.of()) {
            Prize p = prizes.get(String.valueOf(o));
            if (p == null || p.once() != once) {
                throw new IllegalArgumentException(m.get("name") + " 的 " + key + " 里 " + o + (p == null ? " 没有这样奖品" : once ? " 要写 once: true" : " 不能是只给一次的"));
            }
            out.add(p.id());
        }
        return out;
    }

    /** 现在是第几期（从 0 数）；排完了就停在最后一期。 */
    int index(long opened, long now) {
        return (int) Math.min(periods.size() - 1, Math.max(0, (now - opened) / length.toMillis()));
    }

    long endOf(long opened, int index) {
        return opened + (index + 1) * length.toMillis();
    }
}
