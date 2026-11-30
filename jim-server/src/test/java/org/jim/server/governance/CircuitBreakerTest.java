package org.jim.server.governance;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class CircuitBreakerTest {

    @Test
    public void opensAfterThresholdAndRecoversAfterCooldown() {
        CircuitBreaker breaker = new CircuitBreaker(2, 1000L);

        assertTrue(breaker.allow(0L));
        breaker.onFailure(0L);
        assertTrue(breaker.allow(10L));
        breaker.onFailure(10L);

        assertEquals(CircuitBreaker.State.OPEN, breaker.state());
        assertFalse(breaker.allow(20L));
        assertFalse(breaker.allow(999L));

        assertTrue(breaker.allow(2000L));
        assertEquals(CircuitBreaker.State.HALF_OPEN, breaker.state());
        breaker.onSuccess();
        assertEquals(CircuitBreaker.State.CLOSED, breaker.state());
        assertEquals(0, breaker.failures());
    }
}
