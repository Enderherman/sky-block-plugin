package pw.mc1800.sg.guild;

import pw.mc1800.sg.guild.model.Guild;
import pw.mc1800.sg.guild.model.Land;
import pw.mc1800.sg.guild.model.Member;
import pw.mc1800.sg.guild.model.Role;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** sg_guild_* 表的 SQL。所有方法都在数据库线程里调用。 */
final class GuildRepository {

    static final List<List<String>> SCHEMA = List.of(List.of(
            """
            CREATE TABLE IF NOT EXISTS sg_guild (
              id            INT AUTO_INCREMENT PRIMARY KEY,
              name          VARCHAR(16) NOT NULL UNIQUE,
              tag           VARCHAR(8)  NULL,
              leader        CHAR(36) NOT NULL,
              level         INT NOT NULL DEFAULT 1,
              funds         DECIMAL(16,2) NOT NULL DEFAULT 0,
              funds_total   DECIMAL(16,2) NOT NULL DEFAULT 0,
              notice        VARCHAR(255) NULL,
              friendly_fire TINYINT(1) NOT NULL DEFAULT 0,
              member_build  TINYINT(1) NOT NULL DEFAULT 1,
              created_at    DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
              disbanded_at  DATETIME NULL
            ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4""",
            """
            CREATE TABLE IF NOT EXISTS sg_guild_member (
              uuid        CHAR(36) PRIMARY KEY,
              guild_id    INT NOT NULL,
              name        VARCHAR(32) NOT NULL,
              role        TINYINT NOT NULL,
              donated     DECIMAL(16,2) NOT NULL DEFAULT 0,
              joined_at   DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
              last_signin DATE NULL,
              KEY idx_guild (guild_id)
            ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4""",
            """
            CREATE TABLE IF NOT EXISTS sg_guild_land (
              guild_id     INT PRIMARY KEY,
              world        VARCHAR(64) NOT NULL,
              grid_x       INT NOT NULL,
              grid_z       INT NOT NULL,
              side         INT NOT NULL,
              home_x DOUBLE NULL, home_y DOUBLE NULL, home_z DOUBLE NULL,
              home_yaw FLOAT NULL, home_pitch FLOAT NULL,
              frozen_until DATETIME NULL,
              UNIQUE KEY uk_grid (world, grid_x, grid_z)
            ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4""",
            """
            CREATE TABLE IF NOT EXISTS sg_guild_log (
              id         BIGINT AUTO_INCREMENT PRIMARY KEY,
              guild_id   INT NOT NULL,
              actor      CHAR(36) NULL,
              type       VARCHAR(16) NOT NULL,
              amount     DECIMAL(16,2) NULL,
              detail     VARCHAR(255) NULL,
              created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
              KEY idx_guild_time (guild_id, created_at)
            ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4"""),
            // 版本 2（1.0.7）：公会传送点对外开放开关
            List.of("ALTER TABLE sg_guild ADD COLUMN warp_open TINYINT(1) NOT NULL DEFAULT 0"));

    // ---------- 启动时全量加载 ----------

    List<Guild> loadGuilds(Connection c) throws SQLException {
        List<Guild> list = new ArrayList<>();
        try (Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT * FROM sg_guild WHERE disbanded_at IS NULL")) {
            while (rs.next()) {
                Timestamp created = rs.getTimestamp("created_at");
                Guild g = new Guild(rs.getInt("id"), rs.getString("name"), rs.getString("tag"),
                        UUID.fromString(rs.getString("leader")), rs.getInt("level"),
                        rs.getBigDecimal("funds").doubleValue(), rs.getBigDecimal("funds_total").doubleValue(),
                        rs.getString("notice"), rs.getBoolean("friendly_fire"), rs.getBoolean("member_build"),
                        created == null ? LocalDateTime.now() : created.toLocalDateTime());
                g.warpOpen(rs.getBoolean("warp_open"));
                list.add(g);
            }
        }
        return list;
    }

    List<Member> loadMembers(Connection c) throws SQLException {
        List<Member> list = new ArrayList<>();
        try (Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT * FROM sg_guild_member")) {
            while (rs.next()) {
                Date d = rs.getDate("last_signin");
                Timestamp joined = rs.getTimestamp("joined_at");
                list.add(new Member(UUID.fromString(rs.getString("uuid")), rs.getInt("guild_id"), rs.getString("name"),
                        Role.of(rs.getInt("role")), rs.getBigDecimal("donated").doubleValue(),
                        d == null ? null : d.toLocalDate(),
                        joined == null ? LocalDateTime.now() : joined.toLocalDateTime()));
            }
        }
        return list;
    }

    List<Land> loadLands(Connection c) throws SQLException {
        List<Land> list = new ArrayList<>();
        try (Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT * FROM sg_guild_land")) {
            while (rs.next()) {
                Land l = new Land(rs.getInt("guild_id"), rs.getString("world"), rs.getInt("grid_x"),
                        rs.getInt("grid_z"), rs.getInt("side"));
                double hx = rs.getDouble("home_x");
                boolean hasHome = !rs.wasNull();
                if (hasHome) {
                    l.home(hx, rs.getDouble("home_y"), rs.getDouble("home_z"), rs.getFloat("home_yaw"), rs.getFloat("home_pitch"));
                }
                Timestamp f = rs.getTimestamp("frozen_until");
                l.frozenUntil(f == null ? null : f.toLocalDateTime());
                list.add(l);
            }
        }
        return list;
    }

    // ---------- 公会 ----------

    /** @return 新公会 id；同名时抛 SQLIntegrityConstraintViolationException */
    int insertGuild(Connection c, String name, UUID leader, int level) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO sg_guild (name, leader, level) VALUES (?, ?, ?)", Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, name);
            ps.setString(2, leader.toString());
            ps.setInt(3, level);
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    /** 改名；新名字已被占用时抛 SQLIntegrityConstraintViolationException。 */
    void rename(Connection c, int guildId, String name) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("UPDATE sg_guild SET name = ? WHERE id = ?")) {
            ps.setString(1, name);
            ps.setInt(2, guildId);
            ps.executeUpdate();
        }
    }

    void updateGuild(Connection c, Guild g) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "UPDATE sg_guild SET tag = ?, leader = ?, level = ?, notice = ?, friendly_fire = ?, member_build = ?, warp_open = ? WHERE id = ?")) {
            ps.setString(1, g.tag());
            ps.setString(2, g.leader().toString());
            ps.setInt(3, g.level());
            ps.setString(4, g.notice());
            ps.setBoolean(5, g.friendlyFire());
            ps.setBoolean(6, g.memberBuild());
            ps.setBoolean(7, g.warpOpen());
            ps.setInt(8, g.id());
            ps.executeUpdate();
        }
    }

    /**
     * 公会资金增减。delta 为负时要求余额足够，否则返回 false。countTotal 为 true 时同时累加历史捐献。
     */
    boolean addFunds(Connection c, int guildId, double delta, boolean countTotal) throws SQLException {
        String sql = "UPDATE sg_guild SET funds = funds + ?" + (countTotal ? ", funds_total = funds_total + ?" : "")
                + " WHERE id = ?" + (delta < 0 ? " AND funds >= ?" : "");
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            int i = 1;
            ps.setDouble(i++, delta);
            if (countTotal) {
                ps.setDouble(i++, delta);
            }
            ps.setInt(i++, guildId);
            if (delta < 0) {
                ps.setDouble(i, -delta);
            }
            return ps.executeUpdate() == 1;
        }
    }

    void setFunds(Connection c, int guildId, double funds) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("UPDATE sg_guild SET funds = ? WHERE id = ?")) {
            ps.setDouble(1, funds);
            ps.setInt(2, guildId);
            ps.executeUpdate();
        }
    }

    void disband(Connection c, int guildId, LocalDateTime frozenUntil) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("UPDATE sg_guild SET disbanded_at = NOW() WHERE id = ?")) {
            ps.setInt(1, guildId);
            ps.executeUpdate();
        }
        try (PreparedStatement ps = c.prepareStatement("DELETE FROM sg_guild_member WHERE guild_id = ?")) {
            ps.setInt(1, guildId);
            ps.executeUpdate();
        }
        try (PreparedStatement ps = c.prepareStatement("UPDATE sg_guild_land SET frozen_until = ? WHERE guild_id = ?")) {
            ps.setTimestamp(1, Timestamp.valueOf(frozenUntil));
            ps.setInt(2, guildId);
            ps.executeUpdate();
        }
        releaseName(c, guildId);
    }

    /**
     * 解散公会改名：数据库里 name 是 UNIQUE，解散后把名字改掉，让别人能用这个名字。
     */
    private void releaseName(Connection c, int guildId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("UPDATE sg_guild SET name = ? WHERE id = ?")) {
            ps.setString(1, "#" + guildId);
            ps.setInt(2, guildId);
            ps.executeUpdate();
        }
    }

    // ---------- 成员 ----------

    void upsertMember(Connection c, Member m) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO sg_guild_member (uuid, guild_id, name, role, donated, last_signin, joined_at) VALUES (?, ?, ?, ?, ?, ?, ?) "
                        + "ON DUPLICATE KEY UPDATE guild_id = VALUES(guild_id), name = VALUES(name), role = VALUES(role), "
                        + "donated = VALUES(donated), last_signin = VALUES(last_signin)")) {
            ps.setString(1, m.uuid().toString());
            ps.setInt(2, m.guildId());
            ps.setString(3, m.name());
            ps.setInt(4, m.role().code());
            ps.setDouble(5, m.donated());
            ps.setDate(6, m.lastSignin() == null ? null : Date.valueOf(m.lastSignin()));
            ps.setTimestamp(7, Timestamp.valueOf(m.joinedAt()));
            ps.executeUpdate();
        }
    }

    void addDonated(Connection c, UUID uuid, double amount) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("UPDATE sg_guild_member SET donated = donated + ? WHERE uuid = ?")) {
            ps.setDouble(1, amount);
            ps.setString(2, uuid.toString());
            ps.executeUpdate();
        }
    }

    void deleteMember(Connection c, UUID uuid) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("DELETE FROM sg_guild_member WHERE uuid = ?")) {
            ps.setString(1, uuid.toString());
            ps.executeUpdate();
        }
    }

    // ---------- 公会地 ----------

    void upsertLand(Connection c, Land l) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO sg_guild_land (guild_id, world, grid_x, grid_z, side, home_x, home_y, home_z, home_yaw, home_pitch, frozen_until) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE side = VALUES(side), "
                        + "home_x = VALUES(home_x), home_y = VALUES(home_y), home_z = VALUES(home_z), "
                        + "home_yaw = VALUES(home_yaw), home_pitch = VALUES(home_pitch), frozen_until = VALUES(frozen_until)")) {
            ps.setInt(1, l.guildId());
            ps.setString(2, l.world());
            ps.setInt(3, l.gridX());
            ps.setInt(4, l.gridZ());
            ps.setInt(5, l.side());
            setNullableDouble(ps, 6, l.homeX());
            setNullableDouble(ps, 7, l.homeY());
            setNullableDouble(ps, 8, l.homeZ());
            ps.setFloat(9, l.homeYaw());
            ps.setFloat(10, l.homePitch());
            ps.setTimestamp(11, l.frozenUntil() == null ? null : Timestamp.valueOf(l.frozenUntil()));
            ps.executeUpdate();
        }
    }

    void deleteLand(Connection c, int guildId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("DELETE FROM sg_guild_land WHERE guild_id = ?")) {
            ps.setInt(1, guildId);
            ps.executeUpdate();
        }
    }

    // ---------- 日志 ----------

    void log(Connection c, int guildId, UUID actor, String type, Double amount, String detail) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO sg_guild_log (guild_id, actor, type, amount, detail) VALUES (?, ?, ?, ?, ?)")) {
            ps.setInt(1, guildId);
            ps.setString(2, actor == null ? null : actor.toString());
            ps.setString(3, type);
            setNullableDouble(ps, 4, amount);
            ps.setString(5, detail == null ? null : detail.substring(0, Math.min(255, detail.length())));
            ps.executeUpdate();
        }
    }

    private static void setNullableDouble(PreparedStatement ps, int i, Double v) throws SQLException {
        if (v == null) {
            ps.setNull(i, Types.DOUBLE);
        } else {
            ps.setDouble(i, v);
        }
    }
}
