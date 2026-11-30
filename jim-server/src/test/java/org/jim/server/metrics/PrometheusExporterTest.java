package org.jim.server.metrics;

import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertTrue;

public class PrometheusExporterTest {

    @Before
    public void setUp() {
        MetricsRegistry.clear();
    }

    @Test
    public void exposesCountersGaugesAndSummaries() {
        MetricsRegistry.inc("chat.received");
        MetricsRegistry.setGauge("db.pool.active", 3L);
        MetricsRegistry.observe("sql.duration.ms", 12L);
        MetricsRegistry.observe("sql.duration.ms", 20L);

        String text = PrometheusExporter.expose();

        assertTrue(text.contains("jim_chat_received_total 1"));
        assertTrue(text.contains("# TYPE jim_chat_received_total counter"));
        assertTrue(text.contains("jim_db_pool_active 3"));
        assertTrue(text.contains("# TYPE jim_db_pool_active gauge"));
        assertTrue(text.contains("jim_sql_duration_ms_count 2"));
        assertTrue(text.contains("jim_sql_duration_ms_sum 32"));
        assertTrue(text.contains("jim_sql_duration_ms_max 20"));
        assertTrue(text.contains("# TYPE jim_sql_duration_ms summary"));
    }
}
