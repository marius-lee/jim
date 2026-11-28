package org.jim.server.protocol.http.api;

import org.jim.core.http.HttpRequest;
import org.jim.core.http.HttpResponse;
import org.jim.server.metrics.MetricsRegistry;
import org.jim.server.protocol.http.annotation.RequestPath;
import org.jim.server.util.HttpResps;

/** 运维指标接口：GET /api/admin/metrics（新增，不影响既有 API）。 */
@RequestPath(value = "/api/admin")
public class AdminController {

    @RequestPath(value = "/metrics")
    public HttpResponse metrics(HttpRequest request) {
        return HttpResps.json(request, MetricsRegistry.snapshot());
    }
}
