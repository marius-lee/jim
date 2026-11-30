package org.jim.server.governance;

import com.google.common.util.concurrent.RateLimiter;
import org.jim.server.config.GovernanceConfig;
import org.jim.server.metrics.MetricsRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 三期治理运行时门面。TCP/WS/HTTP 命令入口和 SQL 执行统一通过这里做限流与熔断。
 *
 * <p>未配置或未开启时全部方法直接放行，行为与一二期完全一致。</p>
 */
public final class Governance {

    private static final Logger log = LoggerFactory.getLogger(Governance.class);

    private static volatile GovernanceConfig config = new GovernanceConfig();
    private static final Map<String, RateLimiter> LIMITERS = new ConcurrentHashMap<String, RateLimiter>();
    private static final Map<String, CircuitBreaker> BREAKERS = new ConcurrentHashMap<String, CircuitBreaker>();

    private Governance() {
    }

    public static void configure(GovernanceConfig governanceConfig) {
        config = governanceConfig == null ? new GovernanceConfig() : governanceConfig;
        LIMITERS.clear();
        BREAKERS.clear();
        log.info("J-IM governance configured: metrics={}, prometheus={}, rateLimit={}, circuitBreaker={}, graceful={}, reload={}",
                config.isMetricsEnabled(), config.isPrometheusEnabled(), config.isRateLimitEnabled(),
                config.isCircuitBreakerEnabled(), config.isGracefulEnabled(), config.isConfigReloadEnabled());
    }

    public static GovernanceConfig config() {
        return config;
    }

    public static boolean isMetricsEnabled() {
        return config.isMetricsEnabled();
    }

    public static boolean isPrometheusEnabled() {
        return config.isPrometheusEnabled();
    }

    /** 命令级限流：key 一般使用协议名 + 命令号，或 HTTP path。 */
    public static boolean allow(String key) {
        if (!config.isRateLimitEnabled() || key == null) {
            return true;
        }
        RateLimiter limiter = LIMITERS.get(key);
        if (limiter == null) {
            RateLimiter created = RateLimiter.create(config.getRateLimitPermitsPerSecond());
            RateLimiter previous = LIMITERS.putIfAbsent(key, created);
            limiter = previous == null ? created : previous;
        }
        boolean allowed = limiter.tryAcquire();
        if (!allowed) {
            MetricsRegistry.inc("governance.rate.limited");
        }
        return allowed;
    }

    public static boolean checkCircuit(String key) {
        if (!config.isCircuitBreakerEnabled() || key == null) {
            return true;
        }
        CircuitBreaker breaker = breaker(key);
        boolean allowed = breaker.allow(System.currentTimeMillis());
        if (!allowed) {
            MetricsRegistry.inc("governance.circuit.rejected");
        }
        return allowed;
    }

    public static void success(String key) {
        if (config.isCircuitBreakerEnabled() && key != null) {
            breaker(key).onSuccess();
        }
    }

    public static void failure(String key) {
        if (config.isCircuitBreakerEnabled() && key != null) {
            CircuitBreaker breaker = breaker(key);
            boolean wasAllowed = breaker.allow(System.currentTimeMillis());
            // OPEN 状态下的失败不再叠加计数，避免冷却窗口被无限延长。
            if (wasAllowed) {
                breaker.onFailure(System.currentTimeMillis());
            }
        }
    }

    public static CircuitBreaker circuit(String key) {
        return breaker(key);
    }

    /** 测试使用：清空内存中的限流器与熔断器状态。 */
    public static void reset() {
        LIMITERS.clear();
        BREAKERS.clear();
    }

    private static CircuitBreaker breaker(String key) {
        CircuitBreaker breaker = BREAKERS.get(key);
        if (breaker == null) {
            CircuitBreaker created = new CircuitBreaker(config.getCircuitBreakerFailureThreshold(),
                    config.getCircuitBreakerOpenMs());
            CircuitBreaker previous = BREAKERS.putIfAbsent(key, created);
            breaker = previous == null ? created : previous;
        }
        return breaker;
    }
}
