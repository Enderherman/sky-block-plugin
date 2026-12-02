package pw.mc1800.sg.rank;

import java.time.LocalDate;
import java.util.List;

/** 纯计算：等级表、击杀得经验、被杀扣经验。不碰 Bukkit，方便单元测试。 */
public final class RankRules {

    /** 一次击杀的计算结果。reason 为 null 表示正常给经验。 */
    public record Gain(int exp, int dailyExp, LocalDate dailyDate, String reason) {
    }

    private final List<RankLevel> levels;
    private final int expPerKill;
    private final int expLostOnDeath;
    private final boolean allowDemote;
    private final int dailyCap;
    private final int levelGap;

    public RankRules(List<RankLevel> levels, int expPerKill, int expLostOnDeath, boolean allowDemote,
                     int dailyCap, int levelGap) {
        if (levels.isEmpty()) {
            throw new IllegalArgumentException("军衔等级表不能为空");
        }
        this.levels = List.copyOf(levels);
        this.expPerKill = expPerKill;
        this.expLostOnDeath = expLostOnDeath;
        this.allowDemote = allowDemote;
        this.dailyCap = dailyCap;
        this.levelGap = levelGap;
    }

    public List<RankLevel> levels() {
        return levels;
    }

    /** 按累计经验算等级（levels 已按 exp 升序）。 */
    public RankLevel levelFor(int exp) {
        RankLevel result = levels.getFirst();
        for (RankLevel l : levels) {
            if (exp >= l.exp()) {
                result = l;
            }
        }
        return result;
    }

    public RankLevel byId(int id) {
        for (RankLevel l : levels) {
            if (l.id() == id) {
                return l;
            }
        }
        return levels.getFirst();
    }

    /** 下一级；满级返回 null。 */
    public RankLevel next(RankLevel current) {
        int i = levels.indexOf(current);
        return i >= 0 && i + 1 < levels.size() ? levels.get(i + 1) : null;
    }

    /**
     * 击杀方能得多少经验。
     *
     * @param dailyExp    今天已经从击杀得到的经验（dailyDate 不是今天时视为 0）
     * @param killerLevel 击杀方当前等级 id
     * @param victimLevel 被杀方当前等级 id
     */
    public Gain gain(int dailyExp, LocalDate dailyDate, LocalDate today, int killerLevel, int victimLevel) {
        int used = today.equals(dailyDate) ? dailyExp : 0;
        int amount = expPerKill;
        if (levelGap > 0 && killerLevel - victimLevel >= levelGap) {
            amount = amount / 2;
        }
        if (dailyCap > 0) {
            int left = Math.max(0, dailyCap - used);
            if (left == 0) {
                return new Gain(0, used, today, "daily_cap");
            }
            amount = Math.min(amount, left);
        }
        return new Gain(amount, used + amount, today, null);
    }

    /** 被杀后的经验：扣 expLostOnDeath；不允许降级时不会掉到当前等级门槛以下。 */
    public int expAfterDeath(int exp) {
        int after = Math.max(0, exp - expLostOnDeath);
        if (!allowDemote) {
            after = Math.max(after, levelFor(exp).exp());
        }
        return after;
    }
}
