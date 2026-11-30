package org.jim.server.metrics;

import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 进程内轻量指标中心。一期提供计数器；三期增加 Gauge 与 Summary（count/sum/max），
 * 并通过 {@link PrometheusExporter} 输出 Prometheus 文本格式。
 *
 * <p>运行时指标不依赖 Micrometer；如部署环境存在 micrometer-core，
 * 可由 {@link MicrometerBridge} 可选镜像到 Micrometer 全局注册表。</p>
 */
public final class MetricsRegistry {

    private static final ConcurrentHashMap<String, AtomicLong> COUNTERS =
            new ConcurrentHashMap<String, AtomicLong>();
    private static final ConcurrentHashMap<String, AtomicLong> GAUGES =
            new ConcurrentHashMap<String, AtomicLong>();
    private static final ConcurrentHashMap<String, Summary> SUMMARIES =
            new ConcurrentHashMap<String, Summary>();

    private MetricsRegistry() {
    }

    public static void inc(String name) {
        add(name, 1L);
    }

    public static void add(String name, long delta) {
        if (name == null || name.length() == 0) {
            return;
        }
        AtomicLong counter = COUNTERS.get(name);
        if (counter == null) {
            AtomicLong created = new AtomicLong(0L);
            AtomicLong previous = COUNTERS.putIfAbsent(name, created);
            counter = previous == null ? created : previous;
        }
        counter.addAndGet(delta);
        MicrometerBridge.onCounter(name, delta);
    }

    public static long get(String name) {
        AtomicLong counter = name == null ? null : COUNTERS.get(name);
        return counter == null ? 0L : counter.get();
    }

    /** 设置瞬时值（连接池活跃数、队列长度等）。 */
    public static void setGauge(String name, long value) {
        if (name == null || name.length() == 0) {
            return;
        }
        AtomicLong gauge = GAUGES.get(name);
        if (gauge == null) {
            AtomicLong created = new AtomicLong(value);
            AtomicLong previous = GAUGES.putIfAbsent(name, created);
            gauge = previous == null ? created : previous;
        }
        gauge.set(value);
        MicrometerBridge.onGauge(name, value);
    }

    public static long getGauge(String name) {
        AtomicLong gauge = name == null ? null : GAUGES.get(name);
        return gauge == null ? 0L : gauge.get();
    }

    /** 记录一次耗时或数值分布，输出 _count/_sum/_max。 */
    public static void observe(String name, long value) {
        if (name == null || name.length() == 0) {
            return;
        }
        Summary summary = SUMMARIES.get(name);
        if (summary == null) {
            Summary created = new Summary();
            Summary previous = SUMMARIES.putIfAbsent(name, created);
            summary = previous == null ? created : previous;
        }
        summary.record(value);
        MicrometerBridge.onSummary(name, value);
    }

    public static Map<String, Long> snapshot() {
        Map<String, Long> result = new TreeMap<String, Long>();
        for (Map.Entry<String, AtomicLong> entry : COUNTERS.entrySet()) {
            result.put(entry.getKey(), entry.getValue().get());
        }
        return result;
    }

    public static Map<String, Long> snapshotGauges() {
        Map<String, Long> result = new TreeMap<String, Long>();
        for (Map.Entry<String, AtomicLong> entry : GAUGES.entrySet()) {
            result.put(entry.getKey(), entry.getValue().get());
        }
        return result;
    }

    public static Map<String, Summary> snapshotSummaries() {
        return new TreeMap<String, Summary>(SUMMARIES);
    }

    public static void clear() {
        COUNTERS.clear();
        GAUGES.clear();
        SUMMARIES.clear();
        MicrometerBridge.reset();
    }

    /** 简化版直方图：无需外部依赖，提供 count/sum/max 三个可抓取指标。 */
    public static final class Summary {
        private final AtomicLong count = new AtomicLong();
        private final AtomicLong sum = new AtomicLong();
        private final AtomicLong max = new AtomicLong();

        private void record(long value) {
            count.incrementAndGet();
            sum.addAndGet(value);
            long current = max.get();
            while (value > current && !max.compareAndSet(current, value)) {
                current = max.get();
            }
        }

        public long count() {
            return count.get();
        }

        public long sum() {
            return sum.get();
        }

        public long max() {
            return max.get();
        }
    }
}
