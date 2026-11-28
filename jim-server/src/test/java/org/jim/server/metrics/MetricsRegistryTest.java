package org.jim.server.metrics;

import org.junit.Before;
import org.junit.Test;

import java.util.Map;

import static org.junit.Assert.assertEquals;

public class MetricsRegistryTest {

    @Before
    public void setUp() {
        MetricsRegistry.clear();
    }

    @Test
    public void countersAreAccumulatedAndSnapshotted() {
        MetricsRegistry.inc("chat.received");
        MetricsRegistry.add("chat.received", 2L);
        MetricsRegistry.inc("auth.failed");

        assertEquals(3L, MetricsRegistry.get("chat.received"));
        Map<String, Long> snapshot = MetricsRegistry.snapshot();
        assertEquals(2, snapshot.size());
        assertEquals(1L, snapshot.get("auth.failed").longValue());
    }
}
