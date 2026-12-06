package pw.mc1800.sg.rank;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import pw.mc1800.sg.common.util.Durations;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;

/** config.yml 读出来的全部数值。重载时整体替换。 */
public record RankSettings(
        String serverId,
        Set<String> worlds,
        RankRules rules,
        long pairCooldownMillis,
        boolean blockSameIp,
        long newbieMinutes,
        List<String> promoteCommands,
        int prefixWeight,
        String luckPermsPrefixFormat,
        boolean crossServerBroadcast,
        long topCacheMillis,
        int topPageSize) {

    @SuppressWarnings("unchecked")
    public static RankSettings load(FileConfiguration c, Logger log) {
        ConfigurationSection r = c.getConfigurationSection("rank");
        if (r == null) {
            throw new IllegalStateException("config.yml 缺少 rank 段");
        }
        List<RankLevel> levels = new ArrayList<>();
        for (Map<?, ?> m : r.getMapList("levels")) {
            int id = ((Number) m.get("id")).intValue();
            String name = String.valueOf(m.get("name"));
            int exp = ((Number) m.get("exp")).intValue();
            Object p = m.get("prefix");
            String prefix = p == null ? "<gray>[" + name + "]" : String.valueOf(p);
            levels.add(new RankLevel(id, name, exp, prefix));
        }
        levels.sort(Comparator.comparingInt(RankLevel::exp));
        if (levels.isEmpty() || levels.getFirst().exp() != 0) {
            log.warning("rank.levels 第一级的 exp 应该是 0");
        }
        ConfigurationSection af = c.getConfigurationSection("anti-farm");
        if (af == null) {
            af = c.createSection("anti-farm");
        }
        RankRules rules = new RankRules(levels,
                r.getInt("exp-per-kill", 200),
                r.getInt("exp-lost-on-death", 15),
                r.getBoolean("allow-demote", false),
                af.getInt("daily-cap", 300),
                af.getInt("level-gap-halve", 5));
        return new RankSettings(
                c.getString("server-id", "sky1"),
                Set.copyOf(r.getStringList("worlds")),
                rules,
                Durations.toMillis(af.getString("pair-cooldown", "10m"), 600_000),
                af.getBoolean("block-same-ip", true),
                af.getLong("newbie-protect-minutes", 30),
                r.getStringList("on-promote-commands"),
                c.getInt("luckperms.prefix-weight", 100),
                c.getString("luckperms.prefix-format", "legacy"),
                c.getBoolean("broadcast.cross-server", true),
                Durations.toMillis(c.getString("top.cache", "5m"), 300_000),
                c.getInt("top.page-size", 10));
    }
}
