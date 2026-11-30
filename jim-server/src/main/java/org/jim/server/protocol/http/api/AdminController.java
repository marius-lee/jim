package org.jim.server.protocol.http.api;

import org.jim.core.http.HttpRequest;
import org.jim.core.http.HttpResponse;
import org.jim.server.governance.Governance;
import org.jim.server.metrics.MetricsRegistry;
import org.jim.server.metrics.PrometheusExporter;
import org.jim.server.protocol.http.annotation.RequestPath;
import org.jim.server.util.HttpResps;

/** 运维指标接口：GET /api/admin/metrics 与 GET /api/admin/prometheus（新增，不影响既有 API）。 */
@RequestPath(value = "/api/admin")
public class AdminController {

    @RequestPath(value = "/metrics")
    public HttpResponse metrics(HttpRequest request) {
        return HttpResps.json(request, MetricsRegistry.snapshot());
    }

    /**
     * Prometheus 抓取端点。受 jim.metrics.prometheus.enabled 控制，默认关闭；
     * 关闭时返回说明文本而不是 404，便于运维确认开关状态。
     */
    @RequestPath(value = "/prometheus")
    public HttpResponse prometheus(HttpRequest request) {
        String body = Governance.isPrometheusEnabled()
                ? PrometheusExporter.expose()
                : "# J-IM Prometheus exposition is disabled (jim.metrics.prometheus.enabled=false)\n";
        return HttpResps.string(request, body, PrometheusExporter.CONTENT_TYPE);
    }
}
