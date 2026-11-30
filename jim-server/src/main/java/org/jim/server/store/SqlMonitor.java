package org.jim.server.store;

import org.jim.server.config.PoolConfig;
import org.jim.server.governance.Governance;
import org.jim.server.metrics.MetricsRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.SQLException;
import java.util.concurrent.TimeUnit;

/**
 * SQL 执行监控包装：统一记录耗时、慢查询、失败次数，并执行 SQL 熔断检查。
 *
 * <p>开关关闭时仍只做本地计时（开销可忽略），不改变 JDBC 语义；
 * 慢查询标记与熔断均由三期配置控制。</p>
 */
public final class SqlMonitor {

    private static final Logger log = LoggerFactory.getLogger(SqlMonitor.class);
    private static volatile PoolConfig config = new PoolConfig();

    private SqlMonitor() {
    }

    public interface SqlAction<T> {
        T execute() throws SQLException;
    }

    public static void configure(PoolConfig poolConfig) {
        config = poolConfig == null ? new PoolConfig() : poolConfig;
    }

    public static <T> T execute(String operation, SqlAction<T> action) throws SQLException {
        if (!Governance.checkCircuit("sql")) {
            throw new SQLException("SQL circuit breaker is open");
        }
        long start = System.nanoTime();
        try {
            T result = action.execute();
            Governance.success("sql");
            return result;
        } catch (SQLException e) {
            MetricsRegistry.inc("sql.failure");
            Governance.failure("sql");
            throw e;
        } finally {
            long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
            MetricsRegistry.inc("sql.total");
            MetricsRegistry.observe("sql." + safeName(operation) + ".duration.ms", elapsedMs);
            if (config.isSlowQueryEnabled() && elapsedMs > config.getSlowQueryThresholdMs()) {
                MetricsRegistry.inc("sql.slow.query");
                log.warn("slow SQL operation {} took {}ms (threshold={}ms)",
                        operation, elapsedMs, config.getSlowQueryThresholdMs());
            }
            MetricsRegistry.setGauge("db.pool.active", config.getDataSource() instanceof org.jim.server.pool.SimpleConnectionPool
                    ? ((org.jim.server.pool.SimpleConnectionPool) config.getDataSource()).activeCount() : 0L);
            MetricsRegistry.setGauge("db.pool.idle", config.getDataSource() instanceof org.jim.server.pool.SimpleConnectionPool
                    ? ((org.jim.server.pool.SimpleConnectionPool) config.getDataSource()).idleCount() : 0L);
        }
    }

    public static void reset() {
        config = new PoolConfig();
    }

    private static String safeName(String operation) {
        if (operation == null || operation.length() == 0) {
            return "unknown";
        }
        return operation.replaceAll("[^A-Za-z0-9.]", "_");
    }
}
