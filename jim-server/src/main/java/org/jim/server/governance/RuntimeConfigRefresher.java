package org.jim.server.governance;

import org.jim.server.cluster.bus.ScaleOut;
import org.jim.core.utils.Prop;
import org.jim.server.config.GovernanceConfig;
import org.jim.server.config.PoolConfig;
import org.jim.server.store.SqlMonitor;

/**
 * 把热加载文件中的增量 key 应用到运行期治理组件。
 *
 * <p>只刷新轻量开关和阈值；数据源、消息总线、集群路由等重资源仍需重启，避免热更新造成连接泄漏。</p>
 */
public class RuntimeConfigRefresher implements ConfigReloader.Listener {

    private final GovernanceConfig governanceConfig;
    private final PoolConfig poolConfig;

    public RuntimeConfigRefresher(GovernanceConfig governanceConfig, PoolConfig poolConfig) {
        this.governanceConfig = governanceConfig == null ? new GovernanceConfig() : governanceConfig;
        this.poolConfig = poolConfig == null ? new PoolConfig() : poolConfig;
    }

    @Override
    public void onReload(Prop properties) {
        apply(properties);
    }

    public void apply(Prop prop) {
        if (prop == null) {
            return;
        }
        GovernanceConfig g = new GovernanceConfig();
        g.setMetricsEnabled(bool(prop, "jim.metrics.enabled", governanceConfig.isMetricsEnabled()));
        g.setPrometheusEnabled(bool(prop, "jim.metrics.prometheus.enabled", governanceConfig.isPrometheusEnabled()));
        g.setMicrometerEnabled(bool(prop, "jim.metrics.micrometer.enabled", governanceConfig.isMicrometerEnabled()));
        g.setSlowQueryEnabled(bool(prop, "jim.metrics.slowQuery.enabled", governanceConfig.isSlowQueryEnabled()));
        g.setSlowQueryThresholdMs(longValue(prop, "jim.metrics.slowQuery.thresholdMs", governanceConfig.getSlowQueryThresholdMs()));
        g.setRateLimitEnabled(bool(prop, "jim.governance.rateLimit.enabled", governanceConfig.isRateLimitEnabled()));
        g.setRateLimitPermitsPerSecond(doubleValue(prop, "jim.governance.rateLimit.permitsPerSecond",
                governanceConfig.getRateLimitPermitsPerSecond()));
        g.setCircuitBreakerEnabled(bool(prop, "jim.governance.circuitBreaker.enabled", governanceConfig.isCircuitBreakerEnabled()));
        g.setCircuitBreakerFailureThreshold(intValue(prop, "jim.governance.circuitBreaker.failureThreshold",
                governanceConfig.getCircuitBreakerFailureThreshold()));
        g.setCircuitBreakerOpenMs(longValue(prop, "jim.governance.circuitBreaker.openMs", governanceConfig.getCircuitBreakerOpenMs()));
        g.setGracefulEnabled(governanceConfig.isGracefulEnabled());
        g.setGracefulTimeoutMs(longValue(prop, "jim.graceful.timeoutMs", governanceConfig.getGracefulTimeoutMs()));
        g.setConfigReloadEnabled(governanceConfig.isConfigReloadEnabled());
        g.setConfigReloadFile(governanceConfig.getConfigReloadFile());
        g.setConfigReloadIntervalMs(governanceConfig.getConfigReloadIntervalMs());
        Governance.configure(g);

        PoolConfig p = new PoolConfig();
        p.setEnabled(poolConfig.isEnabled());
        p.setMaxActive(poolConfig.getMaxActive());
        p.setMinIdle(poolConfig.getMinIdle());
        p.setMaxWaitMillis(poolConfig.getMaxWaitMillis());
        p.setValidationQuery(poolConfig.getValidationQuery());
        p.setSlowQueryEnabled(g.isSlowQueryEnabled());
        p.setSlowQueryThresholdMs(g.getSlowQueryThresholdMs());
        p.setDataSource(poolConfig.getDataSource());
        SqlMonitor.configure(p);

        ScaleOut.setZoneId(str(prop, "jim.zone.id", ScaleOut.getZoneId()));
        ScaleOut.setPreferLocalZone(bool(prop, "jim.zone.preferLocal", ScaleOut.isPreferLocalZone()));
    }

    private static String str(Prop prop, String key, String defaultValue) {
        String value = prop.get(key);
        return value == null ? defaultValue : value.trim();
    }

    private static boolean bool(Prop prop, String key, boolean defaultValue) {
        Boolean value = prop.getBoolean(key);
        return value == null ? defaultValue : value.booleanValue();
    }

    private static int intValue(Prop prop, String key, int defaultValue) {
        Integer value = prop.getInt(key);
        return value == null ? defaultValue : value.intValue();
    }

    private static long longValue(Prop prop, String key, long defaultValue) {
        Long value = prop.getLong(key);
        return value == null ? defaultValue : value.longValue();
    }

    private static double doubleValue(Prop prop, String key, double defaultValue) {
        String value = prop.get(key);
        if (value == null || value.trim().length() == 0) {
            return defaultValue;
        }
        return Double.parseDouble(value.trim());
    }
}
