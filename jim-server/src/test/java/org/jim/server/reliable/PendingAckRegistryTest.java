package org.jim.server.reliable;

import org.jim.core.packets.ChatBody;
import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class PendingAckRegistryTest {

    @Test
    public void registerAndAcknowledge() {
        PendingAckRegistry registry = new PendingAckRegistry();
        ChatBody body = ChatBody.newBuilder().setId("m1").content("hello").build();
        registry.register("u1", "m1", 100L, PendingAckRegistry.TYPE_LIVE, body, 1000L, 3, 5000L);

        assertEquals(1, registry.size());
        PendingAckRegistry.Entry entry = registry.acknowledge("u1", "m1");
        assertNotNull(entry);
        assertEquals("m1", entry.getMessageId());
        assertEquals(PendingAckRegistry.TYPE_LIVE, entry.getType());
        assertEquals(0, registry.size());
        assertNull(registry.acknowledge("u1", "m1"));
    }

    @Test
    public void dueEntriesHonorRetryInterval() {
        PendingAckRegistry registry = new PendingAckRegistry();
        registry.register("u1", "m2", null, PendingAckRegistry.TYPE_LIVE, null, 5000L, 3, 5000L);
        assertTrue(registry.dueEntries(System.currentTimeMillis()).isEmpty());

        long future = System.currentTimeMillis() + 10000L;
        assertEquals(1, registry.dueEntries(future).size());
    }

    @Test
    public void seqWindowDeduplicates() {
        PendingAckRegistry registry = new PendingAckRegistry();
        assertTrue(registry.acceptSeq("u1", 7L, 60000L));
        assertFalse(registry.acceptSeq("u1", 7L, 60000L));
        assertTrue(registry.acceptSeq("u2", 7L, 60000L));
        assertTrue(registry.acceptSeq("u1", null, 60000L));
    }

    @Test
    public void rescheduleUpdatesAttemptsWithoutRecreatingEntry() {
        PendingAckRegistry registry = new PendingAckRegistry();
        registry.register("u1", "m3", 9L, PendingAckRegistry.TYPE_LIVE, null, 100L, 3, 5000L);
        PendingAckRegistry.Entry original = registry.dueEntries(Long.MAX_VALUE).get(0);

        registry.reschedule(original, System.currentTimeMillis() + 1000L, 1);
        PendingAckRegistry.Entry updated = registry.acknowledge("u1", "m3");
        assertNotNull(updated);
        assertEquals(1, updated.getAttempts());
        assertEquals(Arrays.asList("u1|m3"), Arrays.asList(PendingAckRegistry.key("u1", "m3")));
    }
}
