package pw.mc1800.sg.board;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bukkit.DyeColor;

/** sg_board_* 表的读写。所有方法都在数据库线程里调。 */
final class Repo {

    static final String[] SCHEMA = {
        """
        CREATE TABLE IF NOT EXISTS sg_board_slot (
          slot_no      TINYINT PRIMARY KEY,
          owner        CHAR(36) NULL UNIQUE,
          owner_name   VARCHAR(32) NULL,
          status       TINYINT NOT NULL DEFAULT 0,
          line1        VARCHAR(64) NULL,
          line2        VARCHAR(64) NULL,
          line3        VARCHAR(64) NULL,
          line4        VARCHAR(64) NULL,
          color        VARCHAR(16) NOT NULL DEFAULT 'BLACK',
          glow         BOOLEAN NOT NULL DEFAULT FALSE,
          warp_world   VARCHAR(64) NULL,
          warp_x DOUBLE NULL, warp_y DOUBLE NULL, warp_z DOUBLE NULL,
          warp_yaw FLOAT NULL, warp_pitch FLOAT NULL,
          warp_kind    VARCHAR(8) NOT NULL DEFAULT 'feet',
          res_uuid     CHAR(36) NULL,
          res_name     VARCHAR(64) NULL,
          rent_id      BIGINT NULL,
          rented_at    DATETIME NULL,
          expires_at   DATETIME NULL,
          grace_until  DATETIME NULL,
          auto_renew   BOOLEAN NOT NULL DEFAULT FALSE,
          closed       BOOLEAN NOT NULL DEFAULT FALSE,
          warp_bad     VARCHAR(64) NULL,
          reminded_days TINYINT NOT NULL DEFAULT 0,
          updated_at   DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
        ) DEFAULT CHARSET=utf8mb4
        """,
        """
        CREATE TABLE IF NOT EXISTS sg_board_log (
          id         BIGINT AUTO_INCREMENT PRIMARY KEY,
          slot_no    TINYINT NOT NULL,
          rent_id    BIGINT NULL,
          actor      CHAR(36) NULL,
          type       VARCHAR(16) NOT NULL,
          money      DECIMAL(16,2) NOT NULL DEFAULT 0,
          detail     VARCHAR(512) NULL,
          created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
          KEY idx_slot (slot_no, created_at)
        ) DEFAULT CHARSET=utf8mb4
        """,
        """
        CREATE TABLE IF NOT EXISTS sg_board_visit (
          rent_id    BIGINT NOT NULL,
          visitor    CHAR(36) NOT NULL,
          created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
          PRIMARY KEY (rent_id, visitor)
        ) DEFAULT CHARSET=utf8mb4
        """,
        """
        CREATE TABLE IF NOT EXISTS sg_board_notice (
          id         BIGINT AUTO_INCREMENT PRIMARY KEY,
          player     CHAR(36) NOT NULL,
          message    VARCHAR(512) NOT NULL,
          created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
          KEY idx_player (player)
        ) DEFAULT CHARSET=utf8mb4
        """,
        """
        CREATE TABLE IF NOT EXISTS sg_board_ban (
          player     CHAR(36) PRIMARY KEY,
          until_at   DATETIME NULL,
          reason     VARCHAR(255) NULL,
          created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
        ) DEFAULT CHARSET=utf8mb4
        """
    };

    record LogRow(long time, String type, String actor, double money, String detail) {}

    record Ban(long until, String reason) {}

    static void createTables(Connection c) throws SQLException {
        try (Statement st = c.createStatement()) {
            for (String sql : SCHEMA) {
                st.execute(sql);
            }
        }
        try (PreparedStatement ps = c.prepareStatement("INSERT IGNORE INTO sg_board_slot (slot_no) VALUES (?)")) {
            for (int i = 1; i <= 24; i++) {
                ps.setInt(1, i);
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    static Map<Integer, Slot> loadAll(Connection c) throws SQLException {
        Map<Integer, Slot> out = new HashMap<>();
        try (Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT * FROM sg_board_slot WHERE slot_no BETWEEN 1 AND 24")) {
            while (rs.next()) {
                Slot s = new Slot(rs.getInt("slot_no"));
                String o = rs.getString("owner");
                s.owner = o == null ? null : UUID.fromString(o);
                s.ownerName = rs.getString("owner_name");
                s.status = rs.getInt("status");
                for (int i = 0; i < 4; i++) {
                    s.lines[i] = rs.getString("line" + (i + 1));
                }
                try {
                    s.color = DyeColor.valueOf(rs.getString("color"));
                } catch (IllegalArgumentException e) {
                    s.color = DyeColor.BLACK;
                }
                s.glow = rs.getBoolean("glow");
                s.warpWorld = rs.getString("warp_world");
                s.warpX = rs.getDouble("warp_x");
                s.warpY = rs.getDouble("warp_y");
                s.warpZ = rs.getDouble("warp_z");
                s.warpYaw = rs.getFloat("warp_yaw");
                s.warpPitch = rs.getFloat("warp_pitch");
                s.warpKind = rs.getString("warp_kind");
                s.resUuid = rs.getString("res_uuid");
                s.resName = rs.getString("res_name");
                s.rentId = rs.getLong("rent_id");
                s.rentedAt = millis(rs.getTimestamp("rented_at"));
                s.expiresAt = millis(rs.getTimestamp("expires_at"));
                s.graceUntil = millis(rs.getTimestamp("grace_until"));
                s.autoRenew = rs.getBoolean("auto_renew");
                s.closed = rs.getBoolean("closed");
                s.warpBad = rs.getString("warp_bad");
                s.remindedDays = rs.getInt("reminded_days");
                out.put(s.no, s);
            }
        }
        try (PreparedStatement ps = c.prepareStatement("SELECT COUNT(*) FROM sg_board_visit WHERE rent_id = ?")) {
            for (Slot s : out.values()) {
                if (s.rentId != 0) {
                    ps.setLong(1, s.rentId);
                    try (ResultSet rs = ps.executeQuery()) {
                        s.visits = rs.next() ? rs.getInt(1) : 0;
                    }
                }
            }
        }
        return out;
    }

    /**
     * 抢一块空位：只有这块还空着才写上主人。
     * @return 1 抢到；0 被别人抢走了；-1 这个人已经有一块（owner UNIQUE）
     */
    static int claim(Connection c, int slot, UUID owner, String name) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "UPDATE sg_board_slot SET owner = ?, owner_name = ?, status = 1 WHERE slot_no = ? AND owner IS NULL AND status = 0")) {
            ps.setString(1, owner.toString());
            ps.setString(2, name);
            ps.setInt(3, slot);
            return ps.executeUpdate() == 1 ? 1 : 0;
        } catch (SQLIntegrityConstraintViolationException e) {
            return -1;
        }
    }

    /** 扣钱失败时把抢到的位还回去。 */
    static void unclaim(Connection c, int slot, UUID owner) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "UPDATE sg_board_slot SET owner = NULL, owner_name = NULL, status = 0 WHERE slot_no = ? AND owner = ?")) {
            ps.setInt(1, slot);
            ps.setString(2, owner.toString());
            ps.executeUpdate();
        }
    }

    /** 把内存里这一块整行写回去。 */
    static void save(Connection c, Snapshot s) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
                UPDATE sg_board_slot SET owner = ?, owner_name = ?, status = ?, line1 = ?, line2 = ?, line3 = ?, line4 = ?,
                  color = ?, glow = ?, warp_world = ?, warp_x = ?, warp_y = ?, warp_z = ?, warp_yaw = ?, warp_pitch = ?,
                  warp_kind = ?, res_uuid = ?, res_name = ?, rent_id = ?, rented_at = ?, expires_at = ?, grace_until = ?,
                  auto_renew = ?, closed = ?, warp_bad = ?, reminded_days = ?
                WHERE slot_no = ?""")) {
            int i = 1;
            ps.setString(i++, s.owner);
            ps.setString(i++, s.ownerName);
            ps.setInt(i++, s.status);
            for (int k = 0; k < 4; k++) {
                ps.setString(i++, s.lines[k]);
            }
            ps.setString(i++, s.color);
            ps.setBoolean(i++, s.glow);
            ps.setString(i++, s.warpWorld);
            if (s.warpWorld == null) {
                for (int k = 0; k < 5; k++) {
                    ps.setNull(i++, Types.DOUBLE);
                }
            } else {
                ps.setDouble(i++, s.warpX);
                ps.setDouble(i++, s.warpY);
                ps.setDouble(i++, s.warpZ);
                ps.setFloat(i++, s.warpYaw);
                ps.setFloat(i++, s.warpPitch);
            }
            ps.setString(i++, s.warpKind);
            ps.setString(i++, s.resUuid);
            ps.setString(i++, s.resName);
            if (s.rentId == 0) {
                ps.setNull(i++, Types.BIGINT);
            } else {
                ps.setLong(i++, s.rentId);
            }
            ps.setTimestamp(i++, ts(s.rentedAt));
            ps.setTimestamp(i++, ts(s.expiresAt));
            ps.setTimestamp(i++, ts(s.graceUntil));
            ps.setBoolean(i++, s.autoRenew);
            ps.setBoolean(i++, s.closed);
            ps.setString(i++, s.warpBad);
            ps.setInt(i++, s.remindedDays);
            ps.setInt(i, s.no);
            ps.executeUpdate();
        }
    }

    static void log(Connection c, int slot, long rentId, UUID actor, String type, double money, String detail)
            throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO sg_board_log (slot_no, rent_id, actor, type, money, detail) VALUES (?, ?, ?, ?, ?, ?)")) {
            ps.setInt(1, slot);
            if (rentId == 0) {
                ps.setNull(2, Types.BIGINT);
            } else {
                ps.setLong(2, rentId);
            }
            ps.setString(3, actor == null ? null : actor.toString());
            ps.setString(4, type);
            ps.setDouble(5, money);
            ps.setString(6, detail == null ? null : cut(detail, 512));
            ps.executeUpdate();
        }
    }

    static List<LogRow> logs(Connection c, int slot, int limit) throws SQLException {
        List<LogRow> out = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT created_at, type, actor, money, detail FROM sg_board_log WHERE slot_no = ? ORDER BY id DESC LIMIT ?")) {
            ps.setInt(1, slot);
            ps.setInt(2, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new LogRow(millis(rs.getTimestamp(1)), rs.getString(2), rs.getString(3),
                            rs.getDouble(4), rs.getString(5)));
                }
            }
        }
        return out;
    }

    /** @return true = 这是这个访客本期第一次来 */
    static boolean visit(Connection c, long rentId, UUID visitor) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("INSERT IGNORE INTO sg_board_visit (rent_id, visitor) VALUES (?, ?)")) {
            ps.setLong(1, rentId);
            ps.setString(2, visitor.toString());
            return ps.executeUpdate() == 1;
        }
    }

    static void notice(Connection c, UUID player, String message) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("INSERT INTO sg_board_notice (player, message) VALUES (?, ?)")) {
            ps.setString(1, player.toString());
            ps.setString(2, cut(message, 512));
            ps.executeUpdate();
        }
    }

    /** 取出并删除这个人的离线提醒。 */
    static List<String> takeNotices(Connection c, UUID player) throws SQLException {
        List<String> out = new ArrayList<>();
        List<Long> ids = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement("SELECT id, message FROM sg_board_notice WHERE player = ? ORDER BY id")) {
            ps.setString(1, player.toString());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    ids.add(rs.getLong(1));
                    out.add(rs.getString(2));
                }
            }
        }
        if (!ids.isEmpty()) {
            try (PreparedStatement ps = c.prepareStatement("DELETE FROM sg_board_notice WHERE id = ?")) {
                for (long id : ids) {
                    ps.setLong(1, id);
                    ps.addBatch();
                }
                ps.executeBatch();
            }
        }
        return out;
    }

    static Map<UUID, Ban> bans(Connection c) throws SQLException {
        Map<UUID, Ban> out = new HashMap<>();
        try (Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT player, until_at, reason FROM sg_board_ban")) {
            while (rs.next()) {
                out.put(UUID.fromString(rs.getString(1)), new Ban(millis(rs.getTimestamp(2)), rs.getString(3)));
            }
        }
        return out;
    }

    static void ban(Connection c, UUID player, long until, String reason) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "REPLACE INTO sg_board_ban (player, until_at, reason) VALUES (?, ?, ?)")) {
            ps.setString(1, player.toString());
            ps.setTimestamp(2, ts(until));
            ps.setString(3, reason);
            ps.executeUpdate();
        }
    }

    static void unban(Connection c, UUID player) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("DELETE FROM sg_board_ban WHERE player = ?")) {
            ps.setString(1, player.toString());
            ps.executeUpdate();
        }
    }

    private static long millis(Timestamp t) {
        return t == null ? 0 : t.getTime();
    }

    private static Timestamp ts(long millis) {
        return millis == 0 ? null : new Timestamp(millis);
    }

    private static String cut(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }

    /** 主线程拍下来的一份不可变副本，交给数据库线程写。 */
    record Snapshot(int no, String owner, String ownerName, int status, String[] lines, String color, boolean glow,
                    String warpWorld, double warpX, double warpY, double warpZ, float warpYaw, float warpPitch,
                    String warpKind, String resUuid, String resName, long rentId, long rentedAt, long expiresAt,
                    long graceUntil, boolean autoRenew, boolean closed, String warpBad, int remindedDays) {

        static Snapshot of(Slot s) {
            return new Snapshot(s.no, s.owner == null ? null : s.owner.toString(), s.ownerName, s.status,
                    s.lines.clone(), s.color.name(), s.glow, s.warpWorld, s.warpX, s.warpY, s.warpZ, s.warpYaw,
                    s.warpPitch, s.warpKind, s.resUuid, s.resName, s.rentId, s.rentedAt, s.expiresAt, s.graceUntil,
                    s.autoRenew, s.closed, s.warpBad, s.remindedDays);
        }
    }
}
