package pw.mc1800.sg.rpg;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Set;
import java.util.TreeMap;
import java.util.logging.Logger;

/** config.yml 读出来的不可变设置。 */
record RpgSettings(
        String rankPlaceholder,
        boolean capEnabled,
        NavigableMap<Integer, Integer> capByRank,
        long capMessageCooldownMillis,
        String capMessage,
        String capMessageMax,
        boolean rewardsEnabled,
        double shareThreshold,
        String rankCommand,
        Set<String> rewardWorlds,
        String broadcast,
        String rewardMessage,
        Map<String, MobReward> mobs) {

    /** notify：chat 聊天栏、actionbar 动作栏（适合小怪，不刷屏）、none 不提示。 */
    record MobReward(String name, int rankExp, double fightingXp, boolean broadcast, String notice) {
    }

    static RpgSettings load(FileConfiguration c, Logger log) {
        NavigableMap<Integer, Integer> caps = new TreeMap<>();
        ConfigurationSection cs = c.getConfigurationSection("skill-cap.by-rank");
        if (cs != null) {
            for (String k : cs.getKeys(false)) {
                try {
                    caps.put(Integer.parseInt(k), cs.getInt(k));
                } catch (NumberFormatException e) {
                    log.warning("skill-cap.by-rank 里的 " + k + " 不是数字，已跳过");
                }
            }
        }
        Map<String, MobReward> mobs = new HashMap<>();
        ConfigurationSection ms = c.getConfigurationSection("mob-rewards.mobs");
        if (ms != null) {
            for (String id : ms.getKeys(false)) {
                ConfigurationSection m = ms.getConfigurationSection(id);
                if (m == null) {
                    continue;
                }
                mobs.put(id, new MobReward(m.getString("name", id), m.getInt("rank-exp", 0),
                        m.getDouble("fighting-xp", 0), m.getBoolean("broadcast", false),
                        m.getString("notify", "chat").toLowerCase(java.util.Locale.ROOT)));
            }
        }
        List<String> worlds = c.getStringList("mob-rewards.worlds");
        return new RpgSettings(
                c.getString("rank-placeholder", "%sgrank_level%"),
                c.getBoolean("skill-cap.enabled", true),
                caps,
                c.getLong("skill-cap.message-cooldown-seconds", 120) * 1000L,
                c.getString("skill-cap.message", ""),
                c.getString("skill-cap.message-max", ""),
                c.getBoolean("mob-rewards.enabled", true),
                c.getDouble("mob-rewards.share-threshold", 0.10),
                c.getString("mob-rewards.rank-command", "rank admin add {player} {exp}"),
                Set.copyOf(worlds),
                c.getString("mob-rewards.broadcast", ""),
                c.getString("mob-rewards.message", ""),
                Map.copyOf(mobs));
    }

    /** 该军衔的技能上限；没配置任何档时不限制。 */
    int capFor(int rank) {
        Map.Entry<Integer, Integer> e = capByRank.floorEntry(rank);
        if (e == null) {
            e = capByRank.firstEntry();
        }
        return e == null ? Integer.MAX_VALUE : e.getValue();
    }

    /** 下一个能提高上限的军衔等级，没有返回 null。 */
    Integer nextCapRank(int rank) {
        int cap = capFor(rank);
        for (Map.Entry<Integer, Integer> e : capByRank.tailMap(rank, false).entrySet()) {
            if (e.getValue() > cap) {
                return e.getKey();
            }
        }
        return null;
    }
}
