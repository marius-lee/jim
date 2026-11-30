package org.jim.server.governance;

import org.jim.server.config.GovernanceConfig;
import org.jim.server.metrics.MetricsRegistry;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class GovernanceTest {

    @Before
    public void setUp() {
        MetricsRegistry.clear();
        Governance.reset();
        Governance.configure(new GovernanceConfig());
    }

    @After
    public void tearDown() {
        Governance.reset();
        Governance.configure(new GovernanceConfig());
    }

    @Test
    public void everythingIsPassThroughByDefault() {
        assertTrue(Governance.allow("tcp.COMMAND_CHAT_REQ"));
        assertTrue(Governance.checkCircuit("tcp"));
        assertEquals(0L, MetricsRegistry.get("governance.rate.limited"));
    }

    @Test
    public void rateLimitRejectsExcessRequests() {
        GovernanceConfig config = new GovernanceConfig();
        config.setRateLimitEnabled(true);
        config.setRateLimitPermitsPerSecond(0.01D);
        Governance.configure(config);

        assertTrue(Governance.allow("http./api/message/send"));
        assertFalse(Governance.allow("http./api/message/send"));
        assertEquals(1L, MetricsRegistry.get("governance.rate.limited"));
    }
}
