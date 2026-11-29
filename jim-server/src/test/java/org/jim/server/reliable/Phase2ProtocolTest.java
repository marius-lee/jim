package org.jim.server.reliable;

import org.jim.core.packets.AckBody;
import org.jim.core.packets.Command;
import org.jim.core.packets.RespBody;
import org.jim.core.ImStatus;
import org.jim.core.utils.JsonKit;
import org.junit.Test;

import java.nio.charset.Charset;
import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class Phase2ProtocolTest {

    @Test
    public void newCommandsKeepOrdinalEqualToNumber() {
        assertEquals(21, Command.COMMAND_MESSAGE_ACK_REQ.getNumber());
        assertEquals(21, Command.COMMAND_MESSAGE_ACK_REQ.ordinal());
        assertEquals(22, Command.COMMAND_MESSAGE_ACK_RESP.getNumber());
        assertEquals(22, Command.COMMAND_MESSAGE_ACK_RESP.ordinal());
        assertEquals(Command.COMMAND_MESSAGE_ACK_REQ, Command.forNumber(21));
        assertEquals(Command.COMMAND_MESSAGE_READ_REQ, Command.forNumber(23));
    }

    @Test
    public void respBodySerializesNewCommandNumber() {
        RespBody body = new RespBody(Command.COMMAND_MESSAGE_ACK_RESP, ImStatus.C10022);
        String json = new String(body.toByte(), Charset.forName("UTF-8"));
        assertTrue(json.contains("\"command\":22"));
        assertTrue(json.contains("\"code\":10022"));
    }

    @Test
    public void ackBodyRoundTrip() {
        AckBody ack = AckBody.newBuilder()
                .userId("u1")
                .msgIds(Arrays.asList("m1", "m2"))
                .seq(123L)
                .build();

        AckBody parsed = JsonKit.toBean(ack.toByte(), AckBody.class);
        assertNotNull(parsed);
        assertEquals("u1", parsed.getUserId());
        assertEquals(Arrays.asList("m1", "m2"), parsed.getMsgIds());
        assertEquals(Long.valueOf(123L), parsed.getSeq());
    }

    @Test
    public void readReceiptCommandsAreRegistered() {
        assertEquals(23, Command.COMMAND_MESSAGE_READ_REQ.getNumber());
        assertEquals(24, Command.COMMAND_MESSAGE_READ_RESP.getNumber());
        assertEquals(24, Command.COMMAND_MESSAGE_READ_RESP.ordinal());
    }
}
