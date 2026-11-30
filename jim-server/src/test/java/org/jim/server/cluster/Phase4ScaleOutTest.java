package org.jim.server.cluster;

import org.jim.core.ImPacket;
import org.jim.core.cluster.ImClusterVO;
import org.jim.core.packets.Command;
import org.jim.server.cluster.bus.LocalMessageBus;
import org.jim.server.cluster.bus.MessageEnvelope;
import org.jim.server.cluster.bus.MessageBus;
import org.jim.server.cluster.bus.ScaleOut;
import org.jim.server.cluster.router.ConsistentHashRouter;
import org.jim.server.config.ScaleOutConfig;
import org.junit.After;
import org.junit.Test;

import java.nio.charset.Charset;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class Phase4ScaleOutTest {

    @After
    public void tearDown() {
        ScaleOut.reset();
    }

    @Test
    public void consistentHashIsStableAndSpreadsKeys() {
        ConsistentHashRouter router = new ConsistentHashRouter(64);
        router.addNode("node-a");
        router.addNode("node-b");

        assertEquals(2, router.nodes().size());
        String key = "user-42";
        assertEquals(router.route(key), router.route(key));

        int moved = 0;
        for (int i = 0; i < 50; i++) {
            String k = "user-" + i;
            String owner = router.route(k);
            router.removeNode("node-b");
            if (!owner.equals(router.route(k))) {
                moved++;
            }
            router.addNode("node-b");
        }
        assertTrue("some keys should move when a node leaves", moved > 0);
        assertTrue("not all keys should move with virtual nodes", moved < 50);
    }

    @Test
    public void localBusDeliversEnvelopeToSubscriber() {
        MessageBus bus = new LocalMessageBus();
        final MessageEnvelope[] received = new MessageEnvelope[1];
        bus.subscribe("jim-test", new org.jim.server.cluster.bus.MessageBusListener() {
            @Override
            public void onMessage(String topic, MessageEnvelope envelope) {
                received[0] = envelope;
            }
        });

        MessageEnvelope envelope = new MessageEnvelope();
        envelope.setShardKey("u1");
        bus.publish("jim-test", envelope);

        assertNotNull(received[0]);
        assertEquals("u1", received[0].getShardKey());
        bus.close();
    }

    @Test
    public void envelopeRoundTripKeepsPacketAndRoutingTags() {
        byte[] body = "hello".getBytes(Charset.forName("UTF-8"));
        ImPacket packet = new ImPacket(Command.COMMAND_CHAT_REQ, body);
        packet.setSynSeq(7);
        ImClusterVO vo = new ImClusterVO(packet);
        vo.setClientId("remote-node");

        MessageEnvelope envelope = MessageEnvelope.from(vo, "node-a", "zone-a", "u1",
                MessageEnvelope.TYPE_GATEWAY_CHAT, "u1");
        MessageEnvelope parsed = MessageEnvelope.fromJsonBytes(envelope.toJsonBytes());

        assertEquals("node-a", parsed.getNodeId());
        assertEquals("zone-a", parsed.getZoneId());
        assertEquals("u1", parsed.getShardKey());
        assertEquals(MessageEnvelope.TYPE_GATEWAY_CHAT, parsed.getTargetType());
        assertEquals(Command.COMMAND_CHAT_REQ.getNumber(), parsed.getCmd());
        assertArrayEquals(body, parsed.getBody());
        assertEquals(7L, (long) parsed.getPacket().getSynSeq());
        assertTrue(parsed.getPacket().isFromCluster());
    }

    @Test
    public void shardingRouterFiltersKeysOwnedByOtherNodes() {
        ConsistentHashRouter router = new ConsistentHashRouter(64);
        router.addNode("node-a");
        router.addNode("node-b");

        ScaleOutConfig config = new ScaleOutConfig();
        config.setShardingEnabled(true);
        config.setNodeId("node-a");
        ScaleOut.configure(config, new LocalMessageBus(), router, "node-a");

        assertTrue(ScaleOut.owns("node-a-owned-key") || ScaleOut.owns("user-1"));

        String otherKey = null;
        for (int i = 0; i < 100; i++) {
            String key = "user-" + i;
            if ("node-b".equals(router.route(key))) {
                otherKey = key;
                break;
            }
        }
        assertNotNull("router should map at least one key to node-b", otherKey);
        assertFalse(ScaleOut.owns(otherKey));
    }
}
