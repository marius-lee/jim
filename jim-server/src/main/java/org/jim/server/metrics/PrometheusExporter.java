package org.jim.server.metrics;

import java.util.Map;
import java.util.TreeMap;

/**
 * 无外部依赖的 Prometheus 文本 exposition（text/plain; version=0.0.4）。
 *
 * <p>命名规则：点号转为下划线，统一加 {@code jim_} 前缀；计数器追加 {@code _total}；
 * Summary 展开为 {@code _count/_sum/_max}。指标语义与 Micrometer 的同名指标一致，
 * Prometheus 或兼容抓取端可直接采集。</p>
 */
public final class PrometheusExporter {

    public static final String CONTENT_TYPE = "text/plain; version=0.0.4; charset=utf-8";

    private PrometheusExporter() {
    }

    public static String expose() {
        return expose(new TreeMap<String, Long>(MetricsRegistry.snapshot()),
                new TreeMap<String, Long>(MetricsRegistry.snapshotGauges()),
                new TreeMap<String, MetricsRegistry.Summary>(MetricsRegistry.snapshotSummaries()));
    }

    public static String expose(Map<String, Long> counters, Map<String, Long> gauges,
                                Map<String, MetricsRegistry.Summary> summaries) {
        StringBuilder sb = new StringBuilder(1024);
        sb.append("# J-IM metrics, Prometheus text exposition 0.0.4\n");
        appendCounters(sb, counters);
        appendGauges(sb, gauges);
        appendSummaries(sb, summaries);
        return sb.toString();
    }

    private static void appendCounters(StringBuilder sb, Map<String, Long> counters) {
        for (Map.Entry<String, Long> entry : counters.entrySet()) {
            String name = metricName(entry.getKey()) + "_total";
            sb.append("# HELP ").append(name).append(" J-IM counter ").append(escape(entry.getKey())).append('\n');
            sb.append("# TYPE ").append(name).append(" counter\n");
            sb.append(name).append(' ').append(entry.getValue().longValue()).append('\n');
        }
    }

    private static void appendGauges(StringBuilder sb, Map<String, Long> gauges) {
        for (Map.Entry<String, Long> entry : gauges.entrySet()) {
            String name = metricName(entry.getKey());
            sb.append("# HELP ").append(name).append(" J-IM gauge ").append(escape(entry.getKey())).append('\n');
            sb.append("# TYPE ").append(name).append(" gauge\n");
            sb.append(name).append(' ').append(entry.getValue().longValue()).append('\n');
        }
    }

    private static void appendSummaries(StringBuilder sb, Map<String, MetricsRegistry.Summary> summaries) {
        for (Map.Entry<String, MetricsRegistry.Summary> entry : summaries.entrySet()) {
            String name = metricName(entry.getKey());
            MetricsRegistry.Summary summary = entry.getValue();
            sb.append("# HELP ").append(name).append(" J-IM summary ").append(escape(entry.getKey())).append('\n');
            sb.append("# TYPE ").append(name).append(" summary\n");
            sb.append(name).append("_count ").append(summary.count()).append('\n');
            sb.append(name).append("_sum ").append(summary.sum()).append('\n');
            sb.append(name).append("_max ").append(summary.max()).append('\n');
        }
    }

    /** 转换为合法的 Prometheus 指标名；保留冒号以外的非字母数字字符为下划线。 */
    static String metricName(String raw) {
        if (raw == null || raw.length() == 0) {
            return "jim_unknown";
        }
        StringBuilder sb = new StringBuilder(raw.length() + 4);
        for (int i = 0; i < raw.length(); i++) {
            char c = Character.toLowerCase(raw.charAt(i));
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_') {
                sb.append(c);
            } else {
                sb.append('_');
            }
        }
        if (sb.length() == 0 || (sb.charAt(0) < 'a' || sb.charAt(0) > 'z')) {
            sb.insert(0, "jim_");
        } else if (sb.indexOf("jim_") != 0) {
            sb.insert(0, "jim_");
        }
        return sb.toString();
    }

    private static String escape(String text) {
        if (text == null) {
            return "";
        }
        return text.replace("\\", "\\\\").replace("\n", "\\n").replace("\"", "\\\"");
    }
}
