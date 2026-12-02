package pw.mc1800.sg.rank;

import pw.mc1800.sg.common.db.Database;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** sg_rank_* 表的 SQL。所有方法都在数据库线程里调用。 */
final class RankRepository {

    static final List<List<String>> SCHEMA = List.of(
            List.of("""
                    CREATE TABLE IF NOT EXISTS sg_rank_player (
                      uuid        CHAR(36) PRIMARY KEY,
                      name        VARCHAR(32) NOT NULL,
                      exp         INT NOT NULL DEFAULT 0,
                      level       INT NOT NULL DEFAULT 1,
                      kills       INT NOT NULL DEFAULT 0,
                      deaths      INT NOT NULL DEFAULT 0,
                      daily_exp   INT NOT NULL DEFAULT 0,
                      daily_date  DATE NULL,
                      updated_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
                      KEY idx_exp (exp DESC),
                      KEY idx_name (name)
                    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4""",
                    """
                    CREATE TABLE IF NOT EXISTS sg_rank_kill_log (
                      id          BIGINT AUTO_INCREMENT PRIMARY KEY,
                      server_id   VARCHAR(16) NOT NULL,
                      killer      CHAR(36) NOT NULL,
                      victim      CHAR(36) NOT NULL,
                      exp_gain    INT NOT NULL,
                      reason      VARCHAR(32) NULL,
                      world       VARCHAR(64) NOT NULL,
                      created_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                      KEY idx_pair (killer, victim, created_at)
                    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4"""));

    record TopEntry(String name, int exp, int level) {
    }

    private final Database db;

    RankRepository(Database db) {
        this.db = db;
    }

    Database db() {
        return db;
    }

    /** 进服时调用：没有就建一行，有就更新名字。 */
    void ensure(Connection c, UUID uuid, String name) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO sg_rank_player (uuid, name) VALUES (?, ?) ON DUPLICATE KEY UPDATE name = VALUES(name)")) {
            ps.setString(1, uuid.toString());
            ps.setString(2, name);
            ps.executeUpdate();
        }
    }

    RankData load(Connection c, UUID uuid, boolean forUpdate) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT uuid, name, exp, level, kills, deaths, daily_exp, daily_date FROM sg_rank_player WHERE uuid = ?"
                        + (forUpdate ? " FOR UPDATE" : ""))) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? read(rs) : null;
            }
        }
    }

    RankData findByName(Connection c, String name) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT uuid, name, exp, level, kills, deaths, daily_exp, daily_date FROM sg_rank_player WHERE name = ? "
                        + "ORDER BY updated_at DESC LIMIT 1")) {
            ps.setString(1, name);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? read(rs) : null;
            }
        }
    }

    void save(Connection c, RankData d) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "UPDATE sg_rank_player SET name = ?, exp = ?, level = ?, kills = ?, deaths = ?, daily_exp = ?, daily_date = ? WHERE uuid = ?")) {
            ps.setString(1, d.name());
            ps.setInt(2, d.exp());
            ps.setInt(3, d.level());
            ps.setInt(4, d.kills());
            ps.setInt(5, d.deaths());
            ps.setInt(6, d.dailyExp());
            ps.setDate(7, d.dailyDate() == null ? null : Date.valueOf(d.dailyDate()));
            ps.setString(8, d.uuid().toString());
            ps.executeUpdate();
        }
    }

    void logKill(Connection c, String serverId, UUID killer, UUID victim, int gain, String reason, String world) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO sg_rank_kill_log (server_id, killer, victim, exp_gain, reason, world) VALUES (?, ?, ?, ?, ?, ?)")) {
            ps.setString(1, serverId);
            ps.setString(2, killer.toString());
            ps.setString(3, victim.toString());
            ps.setInt(4, gain);
            ps.setString(5, reason);
            ps.setString(6, world);
            ps.executeUpdate();
        }
    }

    List<TopEntry> top(Connection c, int offset, int limit) throws SQLException {
        List<TopEntry> list = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT name, exp, level FROM sg_rank_player ORDER BY exp DESC, updated_at ASC LIMIT ? OFFSET ?")) {
            ps.setInt(1, limit);
            ps.setInt(2, offset);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new TopEntry(rs.getString(1), rs.getInt(2), rs.getInt(3)));
                }
            }
        }
        return list;
    }

    private static RankData read(ResultSet rs) throws SQLException {
        Date d = rs.getDate("daily_date");
        return new RankData(UUID.fromString(rs.getString("uuid")), rs.getString("name"), rs.getInt("exp"),
                rs.getInt("level"), rs.getInt("kills"), rs.getInt("deaths"), rs.getInt("daily_exp"),
                d == null ? null : d.toLocalDate());
    }
}
