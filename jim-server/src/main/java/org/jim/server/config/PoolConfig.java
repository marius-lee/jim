package org.jim.server.config;

import javax.sql.DataSource;

/**
 * 三期连接池配置。默认关闭；关闭时 JdbcMessageStore/JdbcAccountStore 仍使用 DriverManager 直连。
 *
 * <p>pool.enabled=true 时使用内置的 {@code SimpleConnectionPool}，不引入额外依赖；
 * 也支持通过 {@link #dataSource} 注入业务自建的 Druid/HikariCP DataSource。</p>
 */
public class PoolConfig {

    private boolean enabled = false;
    private int maxActive = 8;
    private int minIdle = 0;
    private long maxWaitMillis = 5000L;
    private String validationQuery = "";
    private boolean slowQueryEnabled = false;
    private long slowQueryThresholdMs = 1000L;

    /** 运行期由 JimServer 创建或业务注入；不参与配置序列化。 */
    private transient DataSource dataSource;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public int getMaxActive() {
        return maxActive;
    }

    public void setMaxActive(int maxActive) {
        this.maxActive = maxActive;
    }

    public int getMinIdle() {
        return minIdle;
    }

    public void setMinIdle(int minIdle) {
        this.minIdle = minIdle;
    }

    public long getMaxWaitMillis() {
        return maxWaitMillis;
    }

    public void setMaxWaitMillis(long maxWaitMillis) {
        this.maxWaitMillis = maxWaitMillis;
    }

    public String getValidationQuery() {
        return validationQuery;
    }

    public void setValidationQuery(String validationQuery) {
        this.validationQuery = validationQuery;
    }

    public boolean isSlowQueryEnabled() {
        return slowQueryEnabled;
    }

    public void setSlowQueryEnabled(boolean slowQueryEnabled) {
        this.slowQueryEnabled = slowQueryEnabled;
    }

    public long getSlowQueryThresholdMs() {
        return slowQueryThresholdMs;
    }

    public void setSlowQueryThresholdMs(long slowQueryThresholdMs) {
        this.slowQueryThresholdMs = slowQueryThresholdMs;
    }

    public DataSource getDataSource() {
        return dataSource;
    }

    public void setDataSource(DataSource dataSource) {
        this.dataSource = dataSource;
    }
}
