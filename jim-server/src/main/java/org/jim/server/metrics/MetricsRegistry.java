package org.jim.server.metrics;

import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 进程内轻量指标计数器。一期用于 HTTP /api/admin/metrics 输出；
 * 二期应接入 Micrometer/Prometheus 并支持标签与 Histogram。
 */
public final class MetricsRegistry {

    private static final ConcurrentHashMap<String, AtomicLong> COUNTERS =
            new ConcurrentHashMap<String, AtomicLong>();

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
    }

    public static long get(String name) {
        AtomicLong counter = name == null ? null : COUNTERS.get(name);
        return counter == null ? 0L : counter.get();
    }

    public static Map<String, Long> snapshot() {
        Map<String, Long> result = new TreeMap<String, Long>();
        for (Map.Entry<String, AtomicLong> entry : COUNTERS.entrySet()) {
            result.put(entry.getKey(), entry.getValue().get());
        }
        return result;
    }

    public static void clear() {
        COUNTERS.clear();
    }
}
