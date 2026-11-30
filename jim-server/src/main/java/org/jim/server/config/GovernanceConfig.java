package org.jim.server.config;

/**
 * 三期治理配置。所有开关默认关闭，保持一二期行为不变。
 *
 * <p>metrics/prometheus 控制指标暴露；rateLimit/circuitBreaker 控制命令级限流与熔断；
 * graceful 控制停机排空；configReload 控制配置文件热更新（不修改全局 PropUtil 缓存）。</p>
 */
public class GovernanceConfig {

    private boolean metricsEnabled = false;
    private boolean prometheusEnabled = false;
    private boolean micrometerEnabled = false;
    private boolean slowQueryEnabled = false;
    private long slowQueryThresholdMs = 1000L;

    private boolean rateLimitEnabled = false;
    private double rateLimitPermitsPerSecond = 50.0D;
    private boolean circuitBreakerEnabled = false;
    private int circuitBreakerFailureThreshold = 5;
    private long circuitBreakerOpenMs = 30000L;

    private boolean gracefulEnabled = false;
    private long gracefulTimeoutMs = 30000L;

    private boolean configReloadEnabled = false;
    private String configReloadFile = "config/jim.properties";
    private long configReloadIntervalMs = 5000L;

    public boolean isMetricsEnabled() {
        return metricsEnabled;
    }

    public void setMetricsEnabled(boolean metricsEnabled) {
        this.metricsEnabled = metricsEnabled;
    }

    public boolean isPrometheusEnabled() {
        return prometheusEnabled;
    }

    public void setPrometheusEnabled(boolean prometheusEnabled) {
        this.prometheusEnabled = prometheusEnabled;
    }

    public boolean isMicrometerEnabled() {
        return micrometerEnabled;
    }

    public void setMicrometerEnabled(boolean micrometerEnabled) {
        this.micrometerEnabled = micrometerEnabled;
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

    public boolean isRateLimitEnabled() {
        return rateLimitEnabled;
    }

    public void setRateLimitEnabled(boolean rateLimitEnabled) {
        this.rateLimitEnabled = rateLimitEnabled;
    }

    public double getRateLimitPermitsPerSecond() {
        return rateLimitPermitsPerSecond;
    }

    public void setRateLimitPermitsPerSecond(double rateLimitPermitsPerSecond) {
        this.rateLimitPermitsPerSecond = rateLimitPermitsPerSecond;
    }

    public boolean isCircuitBreakerEnabled() {
        return circuitBreakerEnabled;
    }

    public void setCircuitBreakerEnabled(boolean circuitBreakerEnabled) {
        this.circuitBreakerEnabled = circuitBreakerEnabled;
    }

    public int getCircuitBreakerFailureThreshold() {
        return circuitBreakerFailureThreshold;
    }

    public void setCircuitBreakerFailureThreshold(int circuitBreakerFailureThreshold) {
        this.circuitBreakerFailureThreshold = circuitBreakerFailureThreshold;
    }

    public long getCircuitBreakerOpenMs() {
        return circuitBreakerOpenMs;
    }

    public void setCircuitBreakerOpenMs(long circuitBreakerOpenMs) {
        this.circuitBreakerOpenMs = circuitBreakerOpenMs;
    }

    public boolean isGracefulEnabled() {
        return gracefulEnabled;
    }

    public void setGracefulEnabled(boolean gracefulEnabled) {
        this.gracefulEnabled = gracefulEnabled;
    }

    public long getGracefulTimeoutMs() {
        return gracefulTimeoutMs;
    }

    public void setGracefulTimeoutMs(long gracefulTimeoutMs) {
        this.gracefulTimeoutMs = gracefulTimeoutMs;
    }

    public boolean isConfigReloadEnabled() {
        return configReloadEnabled;
    }

    public void setConfigReloadEnabled(boolean configReloadEnabled) {
        this.configReloadEnabled = configReloadEnabled;
    }

    public String getConfigReloadFile() {
        return configReloadFile;
    }

    public void setConfigReloadFile(String configReloadFile) {
        this.configReloadFile = configReloadFile;
    }

    public long getConfigReloadIntervalMs() {
        return configReloadIntervalMs;
    }

    public void setConfigReloadIntervalMs(long configReloadIntervalMs) {
        this.configReloadIntervalMs = configReloadIntervalMs;
    }
}
