package pw.mc1800.sg.rank;

import java.time.LocalDate;
import java.util.UUID;

/** sg_rank_player 一行。不可变，改动时生成新对象。 */
public record RankData(UUID uuid, String name, int exp, int level, int kills, int deaths,
                       int dailyExp, LocalDate dailyDate) {

    public static RankData fresh(UUID uuid, String name) {
        return new RankData(uuid, name, 0, 1, 0, 0, 0, null);
    }

    public RankData withExp(int newExp, int newLevel) {
        return new RankData(uuid, name, newExp, newLevel, kills, deaths, dailyExp, dailyDate);
    }

    public RankData withKill(int newExp, int newLevel, int newDaily, LocalDate date) {
        return new RankData(uuid, name, newExp, newLevel, kills + 1, deaths, newDaily, date);
    }

    public RankData withDeath(int newExp, int newLevel) {
        return new RankData(uuid, name, newExp, newLevel, kills, deaths + 1, dailyExp, dailyDate);
    }
}
