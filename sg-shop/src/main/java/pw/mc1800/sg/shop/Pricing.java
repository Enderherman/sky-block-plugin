package pw.mc1800.sg.shop;

import java.util.ArrayList;
import java.util.List;

/**
 * 个人递减价（纯计算，不碰 Bukkit，方便单元测试）。
 * <p>
 * 疲劳值 f：这个玩家这组物品最近卖了多少个（按基础物品计，24 小时线性恢复）。
 * 档位按满价额度 N 的倍数划分，例如 [1→100%, 3→60%, 8→40%, 无穷→20%]：
 * 疲劳在 0~N 按 100%，N~3N 按 60%，3N~8N 按 40%，之后 20%。
 */
public final class Pricing {

    /** upTo：本档上界（N 的倍数，最后一档用 Double.POSITIVE_INFINITY）；factor：本档系数。 */
    public record Tier(double upTo, double factor) {
    }

    private final List<Tier> tiers;

    public Pricing(List<Tier> tiers) {
        if (tiers.isEmpty()) {
            throw new IllegalArgumentException("递减档位不能为空");
        }
        List<Tier> copy = new ArrayList<>(tiers);
        copy.sort((a, b) -> Double.compare(a.upTo(), b.upTo()));
        if (copy.getLast().upTo() != Double.POSITIVE_INFINITY) {
            copy.add(new Tier(Double.POSITIVE_INFINITY, copy.getLast().factor()));
        }
        this.tiers = List.copyOf(copy);
    }

    /** 所有档位系数都 ≥ 1：等于关掉了个人递减。 */
    public boolean isFlat() {
        for (Tier t : tiers) {
            if (t.factor() < 1.0) {
                return false;
            }
        }
        return true;
    }

    public List<Tier> tiers() {
        return tiers;
    }

    /** 疲劳值 f 时的递减系数。quota ≤ 0 视为不递减。 */
    public double factorAt(double fatigue, double quota) {
        if (quota <= 0) {
            return 1.0;
        }
        double x = fatigue / quota;
        for (Tier t : tiers) {
            if (x < t.upTo()) {
                return t.factor();
            }
        }
        return tiers.getLast().factor();
    }

    /**
     * 从疲劳 fatigue 起再卖 qty 个，按「每个基础物品单价 unitPrice」算总价（未乘动态/全局系数）。
     * quota ≤ 0 表示不递减。
     */
    public double value(double fatigue, double qty, double quota, double unitPrice) {
        if (qty <= 0) {
            return 0;
        }
        if (quota <= 0) {
            return qty * unitPrice;
        }
        double total = 0;
        double f = fatigue;
        double left = qty;
        for (Tier t : tiers) {
            double end = t.upTo() * quota;
            if (f >= end) {
                continue;
            }
            double take = Math.min(left, end - f);
            total += take * unitPrice * t.factor();
            f += take;
            left -= take;
            if (left <= 0) {
                break;
            }
        }
        return total;
    }

    /** 线性恢复：每 recoverHours 小时恢复一整个 quota。 */
    public static double recover(double fatigue, double quota, long elapsedMs, double recoverHours) {
        if (fatigue <= 0 || quota <= 0 || recoverHours <= 0 || elapsedMs <= 0) {
            return Math.max(0, fatigue);
        }
        double hours = elapsedMs / 3_600_000.0;
        return Math.max(0, fatigue - quota * hours / recoverHours);
    }

    /** 全服动态系数 = sqrt(基准量 / 近几天日均量)，夹在 [min, max]。没人卖时取 max。 */
    public static double dynamic(double baseline, double avgDaily, double min, double max) {
        if (baseline <= 0) {
            return 1.0;
        }
        if (avgDaily <= 0) {
            return max;
        }
        double m = Math.sqrt(baseline / avgDaily);
        return Math.max(min, Math.min(max, m));
    }
}
