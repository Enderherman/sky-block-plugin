package pw.mc1800.sg.mini;

import pw.mc1800.sg.common.db.Database;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** MySQL 读写（全部在数据库线程里） */
public final class Store {

    public static final List<List<String>> SCHEMA = List.of(List.of(
            "CREATE TABLE IF NOT EXISTS sg_mini_parkour ("
                    + " uuid CHAR(36) NOT NULL, course VARCHAR(32) NOT NULL, name VARCHAR(16) NOT NULL,"
                    + " run_active TINYINT NOT NULL DEFAULT 0, run_level INT NOT NULL DEFAULT 0, run_max INT NOT NULL DEFAULT 0,"
                    + " run_ms BIGINT NOT NULL DEFAULT 0, level_start_ms BIGINT NOT NULL DEFAULT 0,"
                    + " best_level INT NOT NULL DEFAULT 0, best_level_at BIGINT NOT NULL DEFAULT 0,"
                    + " best_ms BIGINT NOT NULL DEFAULT 0, finishes INT NOT NULL DEFAULT 0,"
                    + " updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,"
                    + " PRIMARY KEY (uuid, course), KEY idx_level (course, best_level), KEY idx_ms (course, best_ms)"
                    + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4",
            "CREATE TABLE IF NOT EXISTS sg_mini_pool ("
                    + " uuid CHAR(36) NOT NULL PRIMARY KEY, name VARCHAR(16) NOT NULL,"
                    + " wins INT NOT NULL DEFAULT 0, games INT NOT NULL DEFAULT 0,"
                    + " updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,"
                    + " KEY idx_wins (wins)"
                    + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4"
    ));

    public record Row(String name, long value, long extra) {}

    private final Database db;

    public Store(Database db) {
        this.db = db;
    }

    public CompletableFuture<Map<String, Progress>> load(UUID uuid) {
        return db.query(c -> {
            Map<String, Progress> map = new HashMap<>();
            try (PreparedStatement ps = c.prepareStatement("SELECT * FROM sg_mini_parkour WHERE uuid=?")) {
                ps.setString(1, uuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        Progress p = new Progress(rs.getString("course"));
                        p.active = rs.getInt("run_active") != 0;
                        p.level = rs.getInt("run_level");
                        p.maxLevel = rs.getInt("run_max");
                        p.runMs = rs.getLong("run_ms");
                        p.levelStartMs = rs.getLong("level_start_ms");
                        p.bestLevel = rs.getInt("best_level");
                        p.bestLevelAt = rs.getLong("best_level_at");
                        p.bestMs = rs.getLong("best_ms");
                        p.finishes = rs.getInt("finishes");
                        map.put(p.course, p);
                    }
                }
            }
            return map;
        });
    }

    /** 保存快照（调用方在主线程复制好字段） */
    public CompletableFuture<Void> save(UUID uuid, String name, List<Progress> list) {
        return db.update(c -> {
            try (PreparedStatement ps = c.prepareStatement("INSERT INTO sg_mini_parkour"
                    + " (uuid,course,name,run_active,run_level,run_max,run_ms,level_start_ms,best_level,best_level_at,best_ms,finishes)"
                    + " VALUES (?,?,?,?,?,?,?,?,?,?,?,?) ON DUPLICATE KEY UPDATE name=VALUES(name),"
                    + " run_active=VALUES(run_active),run_level=VALUES(run_level),run_max=VALUES(run_max),run_ms=VALUES(run_ms),"
                    + " level_start_ms=VALUES(level_start_ms),best_level=VALUES(best_level),best_level_at=VALUES(best_level_at),"
                    + " best_ms=VALUES(best_ms),finishes=VALUES(finishes)")) {
                for (Progress p : list) {
                    ps.setString(1, uuid.toString());
                    ps.setString(2, p.course);
                    ps.setString(3, name);
                    ps.setInt(4, p.active ? 1 : 0);
                    ps.setInt(5, p.level);
                    ps.setInt(6, p.maxLevel);
                    ps.setLong(7, p.runMs);
                    ps.setLong(8, p.levelStartMs);
                    ps.setInt(9, p.bestLevel);
                    ps.setLong(10, p.bestLevelAt);
                    ps.setLong(11, p.bestMs);
                    ps.setInt(12, p.finishes);
                    ps.addBatch();
                }
                ps.executeBatch();
            }
        });
    }

    /** 改最快通关时间（按玩家名，离线用），返回改了几行 */
    public CompletableFuture<Integer> setBest(String name, String course, long ms, int finishedLevel) {
        return db.query(c -> {
            try (PreparedStatement ps = c.prepareStatement("UPDATE sg_mini_parkour SET best_ms=?, finishes=GREATEST(finishes,1),"
                    + " best_level=GREATEST(best_level,?), best_level_at=IF(best_level<?, ?, best_level_at) WHERE course=? AND name=?")) {
                ps.setLong(1, ms); ps.setInt(2, finishedLevel); ps.setInt(3, finishedLevel); ps.setLong(4, System.currentTimeMillis());
                ps.setString(5, course); ps.setString(6, name);
                return ps.executeUpdate();
            }
        });
    }

    public CompletableFuture<Void> poolResult(UUID winner, String winnerName, UUID loser, String loserName) {
        return db.update(c -> {
            upsertPool(c, winner, winnerName, 1);
            if (loser != null) upsertPool(c, loser, loserName, 0);
        });
    }

    private static void upsertPool(Connection c, UUID id, String name, int win) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("INSERT INTO sg_mini_pool (uuid,name,wins,games) VALUES (?,?,?,1)"
                + " ON DUPLICATE KEY UPDATE name=VALUES(name), wins=wins+VALUES(wins), games=games+1")) {
            ps.setString(1, id.toString());
            ps.setString(2, name == null ? "?" : name);
            ps.setInt(3, win);
            ps.executeUpdate();
        }
    }

    public CompletableFuture<int[]> poolOf(UUID id) {
        return db.query(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT wins,games FROM sg_mini_pool WHERE uuid=?")) {
                ps.setString(1, id.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? new int[]{rs.getInt(1), rs.getInt(2)} : new int[]{0, 0};
                }
            }
        });
    }

    public CompletableFuture<List<Row>> topLevel(String course, int limit) {
        return list("SELECT name,best_level,best_ms FROM sg_mini_parkour WHERE course=? AND best_level>0"
                + " ORDER BY best_level DESC, best_level_at ASC LIMIT ?", course, limit);
    }

    public CompletableFuture<List<Row>> topTime(String course, int limit) {
        return list("SELECT name,best_ms,finishes FROM sg_mini_parkour WHERE course=? AND best_ms>0"
                + " ORDER BY best_ms ASC LIMIT ?", course, limit);
    }

    public CompletableFuture<List<Row>> topPool(int limit) {
        return list("SELECT name,wins,games FROM sg_mini_pool WHERE wins>0 ORDER BY wins DESC, games ASC LIMIT ?", null, limit);
    }

    private CompletableFuture<List<Row>> list(String sql, String course, int limit) {
        return db.query(c -> {
            List<Row> out = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement(sql)) {
                int i = 1;
                if (course != null) ps.setString(i++, course);
                ps.setInt(i, limit);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) out.add(new Row(rs.getString(1), rs.getLong(2), rs.getLong(3)));
                }
            }
            return out;
        });
    }
}
