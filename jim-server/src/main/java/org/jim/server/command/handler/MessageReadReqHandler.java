package org.jim.server.command.handler;

import org.apache.commons.lang3.StringUtils;
import org.jim.core.ImChannelContext;
import org.jim.core.ImPacket;
import org.jim.core.ImStatus;
import org.jim.core.config.ImConfig;
import org.jim.core.exception.ImException;
import org.jim.core.packets.Command;
import org.jim.core.packets.ReadReceiptBody;
import org.jim.core.packets.RespBody;
import org.jim.core.utils.JsonKit;
import org.jim.server.command.AbstractCmdHandler;
import org.jim.server.config.ImServerConfig;
import org.jim.server.config.PersistenceConfig;
import org.jim.server.config.ReliableConfig;
import org.jim.server.metrics.MetricsRegistry;
import org.jim.server.protocol.ProtocolManager;
import org.jim.server.store.ReliableMessageStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 二期可靠投递：cmd=23 已读回执处理器。
 *
 * <p>默认关闭；只有 jim.reliable.enabled=true 且 jim.reliable.readReceipt.enabled=true 才生效。
 * 回执写入 im_message_read 表，不改动 im_message 既有字段。</p>
 */
public class MessageReadReqHandler extends AbstractCmdHandler {

    private static final Logger log = LoggerFactory.getLogger(MessageReadReqHandler.class);

    @Override
    public Command command() {
        return Command.COMMAND_MESSAGE_READ_REQ;
    }

    @Override
    public ImPacket handler(ImPacket packet, ImChannelContext imChannelContext) throws ImException {
        ImServerConfig config = ImConfig.Global.get();
        ReliableConfig reliableConfig = config == null ? null : config.getReliableConfig();
        if (reliableConfig == null || !reliableConfig.isEnabled() || !reliableConfig.isReadReceiptEnabled()) {
            MetricsRegistry.inc("reliable.read.disabled");
            return response(imChannelContext, ImStatus.C10025);
        }

        ReadReceiptBody body = parse(packet);
        if (body == null || StringUtils.isEmpty(body.getUserId()) || StringUtils.isEmpty(body.getMsgId())) {
            MetricsRegistry.inc("reliable.read.invalid");
            return response(imChannelContext, ImStatus.C10025);
        }

        String boundUserId = imChannelContext == null ? null : imChannelContext.getUserId();
        if (StringUtils.isNotEmpty(boundUserId) && !boundUserId.equals(body.getUserId())) {
            MetricsRegistry.inc("reliable.read.forbidden");
            return response(imChannelContext, ImStatus.C10025);
        }

        PersistenceConfig persistenceConfig = config.getPersistenceConfig();
        ReliableMessageStore store = persistenceConfig == null ? null : persistenceConfig.getMessageStore();
        if (store == null) {
            MetricsRegistry.inc("reliable.read.noStore");
            return response(imChannelContext, ImStatus.C10025);
        }

        try {
            store.markRead(body.getUserId(), body.getMsgId(), body.getReadTime());
            MetricsRegistry.inc("reliable.read.confirmed");
        } catch (Exception e) {
            log.warn("mark read failed, userId={}, msgId={}", body.getUserId(), body.getMsgId(), e);
            MetricsRegistry.inc("reliable.read.failed");
            return response(imChannelContext, ImStatus.C10025);
        }
        return response(imChannelContext, ImStatus.C10024);
    }

    private static ReadReceiptBody parse(ImPacket packet) {
        if (packet == null || packet.getBody() == null) {
            return null;
        }
        try {
            return JsonKit.toBean(packet.getBody(), ReadReceiptBody.class);
        } catch (Exception e) {
            return null;
        }
    }

    private static ImPacket response(ImChannelContext imChannelContext, ImStatus status) throws ImException {
        RespBody respBody = new RespBody(Command.COMMAND_MESSAGE_READ_RESP, status);
        return ProtocolManager.Converter.respPacket(respBody, imChannelContext);
    }
}
