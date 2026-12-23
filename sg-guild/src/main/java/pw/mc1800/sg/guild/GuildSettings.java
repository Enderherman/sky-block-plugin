package pw.mc1800.sg.guild;

import org.bukkit.configuration.file.FileConfiguration;
import pw.mc1800.sg.common.util.Durations;
import pw.mc1800.sg.guild.land.LandGrid;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** config.yml 的全部数值。 */
public record GuildSettings(
        String serverId,
        double createCost,
        int nameMin,
        int nameMax,
        Pattern namePattern,
        long inviteMillis,
        long confirmMillis,
        double signinFunds,
        int noticeMax,
        List<LevelInfo> levels,
        // 公会世界
        String worldName,
        LandGrid grid,
        List<Integer> sideTiers,
        double pricePerBlock,
        int islandY,
        int islandSize,
        String schematic,
        long freezeMillis,
        boolean worldPvp,
        boolean blockMonsterSpawn,
        boolean outsiderUseDoors,
        String fallbackWorld,
        long homeWarmupMillis,
        long homeCooldownMillis,
        int clearBlocksPerTick,
        int freeInitialSide,
        double renameCost,
        boolean renameFromGuildFunds,
        // 平地模式（生存区）：land.mode: flat
        boolean flat,
        int flatGroundY,
        int roadWidth,
        /** 当天在线满几分钟才能公会签到，0 = 不限 */
        int signinMinOnline) {

    /** 公会等级表的一行。 */
    public record LevelInfo(int level, double cost, int maxMembers, int maxSide) {
    }

    public static GuildSettings load(FileConfiguration c) {
        List<LevelInfo> levels = new ArrayList<>();
        for (Map<?, ?> m : c.getMapList("levels")) {
            levels.add(new LevelInfo(
                    ((Number) m.get("level")).intValue(),
                    ((Number) m.get("cost")).doubleValue(),
                    ((Number) m.get("max-members")).intValue(),
                    ((Number) m.get("max-side")).intValue()));
        }
        levels.sort(Comparator.comparingInt(LevelInfo::level));
        if (levels.isEmpty()) {
            throw new IllegalStateException("config.yml 的 levels 不能为空");
        }
        List<Integer> tiers = new ArrayList<>(c.getIntegerList("land.side-tiers"));
        tiers.sort(Integer::compare);
        if (tiers.isEmpty()) {
            throw new IllegalStateException("config.yml 的 land.side-tiers 不能为空");
        }
        return new GuildSettings(
                c.getString("server-id", "sky1"),
                c.getDouble("create-cost", 20000),
                c.getInt("name.min-length", 2),
                c.getInt("name.max-length", 8),
                Pattern.compile(c.getString("name.pattern", "^[\\u4e00-\\u9fa5A-Za-z0-9_]+$")),
                Durations.toMillis(c.getString("invite-expire", "5m"), 300_000),
                Durations.toMillis(c.getString("confirm-expire", "30s"), 30_000),
                c.getDouble("signin-funds", 200),
                c.getInt("notice-max-length", 100),
                levels,
                c.getString("land.world", "gonghui"),
                new LandGrid(c.getInt("land.grid-spacing", 1024), c.getInt("land.grid-offset", 256)),
                tiers,
                c.getDouble("land.price-per-block", 2.5),
                c.getInt("land.island-y", 100),
                c.getInt("land.island-size", 15),
                c.getString("land.schematic", "default.schem"),
                Durations.toMillis(c.getString("land.freeze-after-disband", "7d"), 7 * 86_400_000L),
                c.getBoolean("land.pvp", false),
                c.getBoolean("land.block-monster-spawn", false),
                c.getBoolean("land.outsider-use-doors", false),
                c.getString("land.fallback-world", "zhucheng"),
                Durations.toMillis(c.getString("home.warmup", "3s"), 3000),
                Durations.toMillis(c.getString("home.cooldown", "30s"), 30_000),
                c.getInt("land.clear-blocks-per-tick", 20000),
                c.getInt("land.free-initial-side", 50),
                c.getDouble("rename.cost", 100000),
                !"player".equalsIgnoreCase(c.getString("rename.pay-from", "guild")),
                "flat".equalsIgnoreCase(c.getString("land.mode", "island")),
                c.getInt("land.flat.ground-y", 64),
                c.getInt("land.flat.road-width", 20),
                c.getInt("signin-min-online-minutes", 0));
    }

    /** 平地模式的地形规则；空岛模式返回 null。 */
    public pw.mc1800.sg.guild.land.FlatPattern flatPattern() {
        return flat ? new pw.mc1800.sg.guild.land.FlatPattern(grid, flatGroundY, roadWidth, -64) : null;
    }

    public LevelInfo level(int level) {
        for (LevelInfo l : levels) {
            if (l.level() == level) {
                return l;
            }
        }
        return levels.getFirst();
    }

    /** 下一级；满级返回 null。 */
    public LevelInfo nextLevel(int level) {
        for (LevelInfo l : levels) {
            if (l.level() > level) {
                return l;
            }
        }
        return null;
    }

    /** 当前边长的下一档；已经最大返回 -1。current = 0 表示还没买地。 */
    public int nextTier(int current) {
        for (int t : sideTiers) {
            if (t > current) {
                return t;
            }
        }
        return -1;
    }
}
