package pw.mc1800.sg.common.db;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.plugin.Plugin;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;

/**
 * MySQL 连接池 + 专用异步线程池。主线程不要直接调用 {@link #connection()}。
 * 连接断开时 HikariCP 会自动重连，调用方只需要处理失败的 future（提示「数据繁忙」）。
 */
public final class Database implements AutoCloseable {

    @FunctionalInterface
    public interface SqlFunction<T> {
        T apply(Connection connection) throws SQLException;
    }

    @FunctionalInterface
    public interface SqlConsumer {
        void accept(Connection connection) throws SQLException;
    }

    private final Plugin plugin;
    private final HikariDataSource dataSource;
    private final ExecutorService executor;

    private Database(Plugin plugin, HikariDataSource dataSource, int threads) {
        this.plugin = plugin;
        this.dataSource = dataSource;
        AtomicInteger counter = new AtomicInteger();
        this.executor = Executors.newFixedThreadPool(threads, r -> {
            Thread t = new Thread(r, plugin.getName() + "-db-" + counter.incrementAndGet());
            t.setDaemon(true);
            return t;
        });
    }

    /** 按 config.yml 的 database 段建立连接池。连不上数据库也不会抛异常，只记日志（之后每次操作会重试）。 */
    public static Database open(Plugin plugin, ConfigurationSection section) {
        if (section == null) {
            throw new IllegalArgumentException("config.yml 缺少 database 段");
        }
        HikariConfig cfg = new HikariConfig();
        String host = section.getString("host", "127.0.0.1");
        int port = section.getInt("port", 3306);
        String name = section.getString("name", "sg");
        String params = section.getString("params",
                "useUnicode=true&characterEncoding=utf8&useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Shanghai");
        cfg.setJdbcUrl("jdbc:mysql://" + host + ":" + port + "/" + name + "?" + params);
        cfg.setUsername(section.getString("user", "root"));
        cfg.setPassword(section.getString("password", ""));
        cfg.setDriverClassName("com.mysql.cj.jdbc.Driver");
        cfg.setPoolName(plugin.getName() + "-pool");
        cfg.setMaximumPoolSize(section.getInt("pool-size", 6));
        cfg.setMinimumIdle(1);
        cfg.setConnectionTimeout(section.getLong("connection-timeout-ms", 5000));
        cfg.setMaxLifetime(section.getLong("max-lifetime-ms", 1_800_000));
        // 启动时连不上也先把池建起来，不让插件加载失败
        cfg.setInitializationFailTimeout(-1);
        HikariDataSource ds = new HikariDataSource(cfg);
        return new Database(plugin, ds, Math.max(2, section.getInt("threads", 3)));
    }

    public Connection connection() throws SQLException {
        return dataSource.getConnection();
    }

    /** 在数据库线程里执行，返回结果。 */
    public <T> CompletableFuture<T> query(SqlFunction<T> fn) {
        return CompletableFuture.supplyAsync(() -> {
            try (Connection c = connection()) {
                return fn.apply(c);
            } catch (SQLException e) {
                throw new DatabaseException(e);
            }
        }, executor);
    }

    /** 在数据库线程里执行，无返回值。 */
    public CompletableFuture<Void> update(SqlConsumer fn) {
        return query(c -> {
            fn.accept(c);
            return null;
        });
    }

    /** 在一个事务里执行；出错自动回滚。 */
    public <T> CompletableFuture<T> transaction(SqlFunction<T> fn) {
        return query(c -> {
            boolean auto = c.getAutoCommit();
            c.setAutoCommit(false);
            try {
                T result = fn.apply(c);
                c.commit();
                return result;
            } catch (SQLException | RuntimeException e) {
                c.rollback();
                throw e;
            } finally {
                c.setAutoCommit(auto);
            }
        });
    }

    /** 记录数据库错误（不打整段堆栈，避免刷屏）。 */
    public void logError(String what, Throwable t) {
        Throwable cause = t;
        while (cause.getCause() != null && (cause instanceof DatabaseException || cause instanceof java.util.concurrent.CompletionException)) {
            cause = cause.getCause();
        }
        plugin.getLogger().log(Level.WARNING, "数据库操作失败（" + what + "）：" + cause);
    }

    @Override
    public void close() {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(10, TimeUnit.SECONDS)) {
                plugin.getLogger().warning("关服时仍有数据库任务未完成，已强制停止");
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        dataSource.close();
    }
}
