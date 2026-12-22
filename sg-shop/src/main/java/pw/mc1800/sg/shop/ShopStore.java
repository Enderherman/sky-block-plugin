package pw.mc1800.sg.shop;

import pw.mc1800.sg.common.db.Database;
import pw.mc1800.sg.common.db.SchemaMigrator;

import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;

/** 数据库读写。所有方法返回 future，在数据库线程执行。 */
final class ShopStore {

    static final String P = "sg_shop";

    private static final List<List<String>> SCHEMA = List.of(List.of(
            "CREATE TABLE IF NOT EXISTS sg_shop_player ("
                    + " uuid CHAR(36) NOT NULL PRIMARY KEY, name VARCHAR(16) NOT NULL,"
                    + " remainder DOUBLE NOT NULL DEFAULT 0, last_seen DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,"
                    + " KEY idx_seen (last_seen)) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4",
            "CREATE TABLE IF NOT EXISTS sg_shop_fatigue ("
                    + " uuid CHAR(36) NOT NULL, grp VARCHAR(32) NOT NULL, fatigue DOUBLE NOT NULL, updated_ms BIGINT NOT NULL,"
                    + " PRIMARY KEY (uuid, grp)) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4",
            "CREATE TABLE IF NOT EXISTS sg_shop_sell_log ("
                    + " id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, ts DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,"
                    + " uuid CHAR(36) NOT NULL, name VARCHAR(16) NOT NULL, grp VARCHAR(32) NOT NULL,"
                    + " qty DOUBLE NOT NULL, value DOUBLE NOT NULL, fee DOUBLE NOT NULL DEFAULT 0, remote TINYINT NOT NULL DEFAULT 0,"
                    + " KEY idx_ts (ts), KEY idx_uuid (uuid)) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4",
            "CREATE TABLE IF NOT EXISTS sg_shop_daily ("
                    + " day DATE NOT NULL, grp VARCHAR(32) NOT NULL, qty DOUBLE NOT NULL DEFAULT 0, value DOUBLE NOT NULL DEFAULT 0,"
                    + " PRIMARY KEY (day, grp)) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4",
            "CREATE TABLE IF NOT EXISTS sg_shop_spend_log ("
                    + " id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, ts DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,"
                    + " uuid CHAR(36) NOT NULL, name VARCHAR(16) NOT NULL, kind VARCHAR(16) NOT NULL, item VARCHAR(64) NOT NULL,"
                    + " amount INT NOT NULL, price DOUBLE NOT NULL, KEY idx_ts (ts)) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4",
            "CREATE TABLE IF NOT EXISTS sg_shop_paused ("
                    + " grp VARCHAR(32) NOT NULL PRIMARY KEY, reason VARCHAR(255) NOT NULL,"
                    + " ts DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4"
    ), List.of(
            "ALTER TABLE sg_shop_spend_log ADD COLUMN fee DOUBLE NOT NULL DEFAULT 0"
    ));

    record Fat(double fatigue, long updatedMs) {
    }

    static final class PlayerRow {
        double remainder;
        final Map<String, Fat> fatigue = new HashMap<>();
    }

    record SellRow(UUID uuid, String name, String grp, double qty, double value, double fee, boolean remote) {
    }

    /** 动态价要的统计：每组近 3 天、近 7 天（不含今天）的日均量，今天的量；活跃人数；最早有记录的日期。 */
    record Stats(Map<String, Double> avg3, Map<String, Double> avg7, Map<String, Double> today, int active7, LocalDate firstDay) {
    }

    private final Database db;

    ShopStore(Database db) {
        this.db = db;
    }

    Database db() {
        return db;
    }

    CompletableFuture<Void> migrate(Logger log) {
        return db.update(c -> SchemaMigrator.migrate(c, P, SCHEMA, log));
    }

    CompletableFuture<PlayerRow> loadPlayer(UUID id, String name) {
        return db.query(c -> {
            PlayerRow r = new PlayerRow();
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO sg_shop_player (uuid, name) VALUES (?, ?)"
                            + " ON DUPLICATE KEY UPDATE name = VALUES(name), last_seen = CURRENT_TIMESTAMP")) {
                ps.setString(1, id.toString());
                ps.setString(2, name);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = c.prepareStatement("SELECT remainder FROM sg_shop_player WHERE uuid = ?")) {
                ps.setString(1, id.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        r.remainder = rs.getDouble(1);
                    }
                }
            }
            try (PreparedStatement ps = c.prepareStatement("SELECT grp, fatigue, updated_ms FROM sg_shop_fatigue WHERE uuid = ?")) {
                ps.setString(1, id.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        r.fatigue.put(rs.getString(1), new Fat(rs.getDouble(2), rs.getLong(3)));
                    }
                }
            }
            return r;
        });
    }

    /** 卖出后一次写入：疲劳、零头、日志、每日汇总。 */
    CompletableFuture<Void> saveSale(UUID id, double remainder, Map<String, Fat> changed, List<SellRow> rows, LocalDate day) {
        return db.transaction(c -> {
            try (PreparedStatement ps = c.prepareStatement("UPDATE sg_shop_player SET remainder = ? WHERE uuid = ?")) {
                ps.setDouble(1, remainder);
                ps.setString(2, id.toString());
                ps.executeUpdate();
            }
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO sg_shop_fatigue (uuid, grp, fatigue, updated_ms) VALUES (?, ?, ?, ?)"
                            + " ON DUPLICATE KEY UPDATE fatigue = VALUES(fatigue), updated_ms = VALUES(updated_ms)")) {
                for (Map.Entry<String, Fat> e : changed.entrySet()) {
                    ps.setString(1, id.toString());
                    ps.setString(2, e.getKey());
                    ps.setDouble(3, e.getValue().fatigue());
                    ps.setLong(4, e.getValue().updatedMs());
                    ps.addBatch();
                }
                ps.executeBatch();
            }
            try (PreparedStatement log = c.prepareStatement(
                    "INSERT INTO sg_shop_sell_log (uuid, name, grp, qty, value, fee, remote) VALUES (?, ?, ?, ?, ?, ?, ?)");
                 PreparedStatement daily = c.prepareStatement(
                         "INSERT INTO sg_shop_daily (day, grp, qty, value) VALUES (?, ?, ?, ?)"
                                 + " ON DUPLICATE KEY UPDATE qty = qty + VALUES(qty), value = value + VALUES(value)")) {
                for (SellRow r : rows) {
                    log.setString(1, r.uuid().toString());
                    log.setString(2, r.name());
                    log.setString(3, r.grp());
                    log.setDouble(4, r.qty());
                    log.setDouble(5, r.value());
                    log.setDouble(6, r.fee());
                    log.setInt(7, r.remote() ? 1 : 0);
                    log.addBatch();
                    daily.setDate(1, Date.valueOf(day));
                    daily.setString(2, r.grp());
                    daily.setDouble(3, r.qty());
                    daily.setDouble(4, r.value());
                    daily.addBatch();
                }
                log.executeBatch();
                daily.executeBatch();
            }
            return null;
        });
    }

    CompletableFuture<Void> logSpend(UUID id, String name, String kind, String item, int amount, double price) {
        return logSpend(id, name, kind, item, amount, price, 0);
    }

    CompletableFuture<Void> logSpend(UUID id, String name, String kind, String item, int amount, double price, double fee) {
        return db.update(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO sg_shop_spend_log (uuid, name, kind, item, amount, price, fee) VALUES (?, ?, ?, ?, ?, ?, ?)")) {
                ps.setString(1, id.toString());
                ps.setString(2, name);
                ps.setString(3, kind);
                ps.setString(4, item.length() > 64 ? item.substring(0, 64) : item);
                ps.setInt(5, amount);
                ps.setDouble(6, price);
                ps.setDouble(7, fee);
                ps.executeUpdate();
            }
        });
    }

    CompletableFuture<Stats> stats(LocalDate today) {
        return db.query(c -> {
            Map<String, Double> sum3 = new HashMap<>();
            Map<String, Double> sum7 = new HashMap<>();
            Map<String, Double> now = new HashMap<>();
            try (PreparedStatement ps = c.prepareStatement("SELECT day, grp, qty FROM sg_shop_daily WHERE day >= ?")) {
                ps.setDate(1, Date.valueOf(today.minusDays(7)));
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        LocalDate d = rs.getDate(1).toLocalDate();
                        String g = rs.getString(2);
                        double q = rs.getDouble(3);
                        if (d.equals(today)) {
                            now.merge(g, q, Double::sum);
                            continue;
                        }
                        sum7.merge(g, q, Double::sum);
                        if (!d.isBefore(today.minusDays(3))) {
                            sum3.merge(g, q, Double::sum);
                        }
                    }
                }
            }
            Map<String, Double> avg3 = new HashMap<>();
            sum3.forEach((k, v) -> avg3.put(k, v / 3.0));
            Map<String, Double> avg7 = new HashMap<>();
            sum7.forEach((k, v) -> avg7.put(k, v / 7.0));
            int active = 0;
            try (Statement st = c.createStatement();
                 ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM sg_shop_player WHERE last_seen >= NOW() - INTERVAL 7 DAY")) {
                if (rs.next()) {
                    active = rs.getInt(1);
                }
            }
            LocalDate first = null;
            try (Statement st = c.createStatement();
                 ResultSet rs = st.executeQuery("SELECT MIN(day) FROM sg_shop_daily")) {
                if (rs.next() && rs.getDate(1) != null) {
                    first = rs.getDate(1).toLocalDate();
                }
            }
            return new Stats(avg3, avg7, now, active, first);
        });
    }

    CompletableFuture<Set<String>> loadPaused() {
        return db.query(c -> {
            Set<String> out = new HashSet<>();
            try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery("SELECT grp FROM sg_shop_paused")) {
                while (rs.next()) {
                    out.add(rs.getString(1));
                }
            }
            return out;
        });
    }

    CompletableFuture<Void> setPaused(String grp, String reason, boolean paused) {
        return db.update(c -> {
            if (paused) {
                try (PreparedStatement ps = c.prepareStatement(
                        "INSERT INTO sg_shop_paused (grp, reason) VALUES (?, ?) ON DUPLICATE KEY UPDATE reason = VALUES(reason)")) {
                    ps.setString(1, grp);
                    ps.setString(2, reason.length() > 255 ? reason.substring(0, 255) : reason);
                    ps.executeUpdate();
                }
            } else {
                try (PreparedStatement ps = c.prepareStatement("DELETE FROM sg_shop_paused WHERE grp = ?")) {
                    ps.setString(1, grp);
                    ps.executeUpdate();
                }
            }
        });
    }

}
