package org.jim.server.metrics;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Method;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 可选的 Micrometer 桥接：仅通过反射访问 micrometer-core，项目本身不引入该依赖。
 *
 * <p>部署 classpath 中存在 micrometer-core 且 jim.metrics.micrometer.enabled=true 时，
 * {@link #bind()} 会把 MetricsRegistry 的计数器/仪表/耗时同步到 Micrometer 全局注册表；
 * 依赖不存在时安全降级为 no-op，不抛异常、不影响启动。</p>
 */
public final class MicrometerBridge {

    private static final Logger log = LoggerFactory.getLogger(MicrometerBridge.class);

    private static volatile boolean enabled = false;
    private static Object registry;
    private static Method counterMethod;
    private static Method counterIncrementMethod;
    private static Method gaugeMethod;
    private static Method timerMethod;
    private static Method timerRecordMethod;
    private static Method durationOfMillis;
    private static final ConcurrentHashMap<String, Object> counters = new ConcurrentHashMap<String, Object>();
    private static final ConcurrentHashMap<String, AtomicLong> gauges = new ConcurrentHashMap<String, AtomicLong>();

    private MicrometerBridge() {
    }

    /** 尝试绑定；返回是否真正接上了 Micrometer。 */
    public static boolean bind() {
        if (enabled) {
            return true;
        }
        try {
            Class<?> metricsClass = Class.forName("io.micrometer.core.instrument.Metrics");
            registry = metricsClass.getField("globalRegistry").get(null);
            counterMethod = registry.getClass().getMethod("counter", String.class, String[].class);
            counterIncrementMethod = Class.forName("io.micrometer.core.instrument.Counter")
                    .getMethod("increment", double.class);
            gaugeMethod = registry.getClass().getMethod("gauge", String.class, Number.class);
            Class<?> timerClass = Class.forName("io.micrometer.core.instrument.Timer");
            timerMethod = registry.getClass().getMethod("timer", String.class, String[].class);
            timerRecordMethod = timerClass.getMethod("record", Class.forName("java.time.Duration"));
            durationOfMillis = Class.forName("java.time.Duration").getMethod("ofMillis", long.class);
            enabled = true;
            log.info("Micrometer bridge bound to global registry");
            return true;
        } catch (Throwable t) {
            enabled = false;
            log.info("Micrometer bridge disabled (micrometer-core not available): {}", t.toString());
            return false;
        }
    }

    public static boolean isBound() {
        return enabled;
    }

    public static void onCounter(String name, long delta) {
        if (!enabled) {
            return;
        }
        try {
            Object counter = counters.get(name);
            if (counter == null) {
                Object created = counterMethod.invoke(registry, PrometheusExporter.metricName(name), new String[0]);
                Object previous = counters.putIfAbsent(name, created);
                counter = previous == null ? created : previous;
            }
            counterIncrementMethod.invoke(counter, Double.valueOf(delta));
        } catch (Throwable t) {
            log.debug("Micrometer counter bridge failed: {}", t.toString());
        }
    }

    public static void onGauge(String name, long value) {
        if (!enabled) {
            return;
        }
        try {
            AtomicLong gauge = gauges.get(name);
            if (gauge == null) {
                AtomicLong created = new AtomicLong(value);
                AtomicLong previous = gauges.putIfAbsent(name, created);
                gauge = previous == null ? created : previous;
                gaugeMethod.invoke(registry, PrometheusExporter.metricName(name), gauge);
            }
            gauge.set(value);
        } catch (Throwable t) {
            log.debug("Micrometer gauge bridge failed: {}", t.toString());
        }
    }

    public static void onSummary(String name, long value) {
        if (!enabled) {
            return;
        }
        try {
            Object timer = timerMethod.invoke(registry, PrometheusExporter.metricName(name), new String[0]);
            Object duration = durationOfMillis.invoke(null, Long.valueOf(value));
            timerRecordMethod.invoke(timer, duration);
        } catch (Throwable t) {
            log.debug("Micrometer timer bridge failed: {}", t.toString());
        }
    }

    public static void reset() {
        counters.clear();
        gauges.clear();
    }
}
