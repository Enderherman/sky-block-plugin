package pw.mc1800.sg.common.db;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.logging.Logger;

/**
 * 每个插件自己的建表/迁移：在 {@code <prefix>_schema} 表里记版本号，按顺序执行没跑过的版本。
 * 版本 1 = 第一组 SQL，版本 2 = 第二组……只能往后追加，不能改已经发布的。
 */
public final class SchemaMigrator {

    private SchemaMigrator() {
    }

    /**
     * @param tablePrefix 例如 {@code sg_rank}，会建 {@code sg_rank_schema}
     * @param versions    每个元素是一组要执行的 SQL 语句
     */
    public static void migrate(Connection c, String tablePrefix, List<List<String>> versions, Logger logger) throws SQLException {
        String schemaTable = tablePrefix + "_schema";
        try (Statement st = c.createStatement()) {
            st.executeUpdate("CREATE TABLE IF NOT EXISTS " + schemaTable
                    + " (version INT NOT NULL PRIMARY KEY, applied_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP)"
                    + " ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
        }
        int current = 0;
        try (Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT COALESCE(MAX(version), 0) FROM " + schemaTable)) {
            if (rs.next()) {
                current = rs.getInt(1);
            }
        }
        for (int v = current + 1; v <= versions.size(); v++) {
            logger.info("数据库升级到版本 " + v + "（" + schemaTable + "）");
            try (Statement st = c.createStatement()) {
                for (String sql : versions.get(v - 1)) {
                    st.executeUpdate(sql);
                }
                st.executeUpdate("INSERT INTO " + schemaTable + " (version) VALUES (" + v + ")");
            }
        }
    }
}
