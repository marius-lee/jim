package org.jim.server.command.handler;

import org.apache.commons.lang3.StringUtils;
import org.jim.core.ImChannelContext;
import org.jim.core.ImPacket;
import org.jim.core.ImStatus;
import org.jim.core.config.ImConfig;
import org.jim.core.exception.ImException;
import org.jim.core.packets.AckBody;
import org.jim.core.packets.Command;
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

import java.util.List;

/**
 * 二期可靠投递：cmd=21 客户端 ACK 处理器。
 *
 * <p>默认关闭；只有 jim.reliable.enabled=true 且 jim.reliable.ack.enabled=true 才真正生效。
 * 老客户端不会发送该 cmd，因此不改变 cmd 1~20 的任何行为。</p>
 */
public class MessageAckReqHandler extends AbstractCmdHandler {

    private static final Logger log = LoggerFactory.getLogger(MessageAckReqHandler.class);

    @Override
    public Command command() {
        return Command.COMMAND_MESSAGE_ACK_REQ;
    }

    @Override
    public ImPacket handler(ImPacket packet, ImChannelContext imChannelContext) throws ImException {
        ImServerConfig config = ImConfig.Global.get();
        ReliableConfig reliableConfig = config == null ? null : config.getReliableConfig();
        if (reliableConfig == null || !reliableConfig.isEnabled() || !reliableConfig.isAckEnabled()) {
            MetricsRegistry.inc("reliable.ack.disabled");
            return response(imChannelContext, ImStatus.C10023);
        }

        AckBody body = parse(packet);
        if (body == null || StringUtils.isEmpty(body.getUserId())
                || body.getMsgIds() == null || body.getMsgIds().isEmpty()) {
            MetricsRegistry.inc("reliable.ack.invalid");
            return response(imChannelContext, ImStatus.C10023);
        }

        // 防止用户 A 确认用户 B 的离线消息。
        String boundUserId = imChannelContext == null ? null : imChannelContext.getUserId();
        if (StringUtils.isNotEmpty(boundUserId) && !boundUserId.equals(body.getUserId())) {
            MetricsRegistry.inc("reliable.ack.forbidden");
            return response(imChannelContext, ImStatus.C10023);
        }

        // 重复 ACK 视为成功，避免客户端重发 ACK 时收到错误。
        if (!reliableConfig.acceptSeq(body.getUserId(), body.getSeq())) {
            MetricsRegistry.inc("reliable.ack.duplicate");
            return response(imChannelContext, ImStatus.C10022);
        }

        PersistenceConfig persistenceConfig = config.getPersistenceConfig();
        ReliableMessageStore store = persistenceConfig == null ? null : persistenceConfig.getMessageStore();
        if (store == null) {
            log.warn("ACK received but no ReliableMessageStore configured, userId={}", body.getUserId());
            MetricsRegistry.inc("reliable.ack.noStore");
            return response(imChannelContext, ImStatus.C10023);
        }

        for (String msgId : body.getMsgIds()) {
            if (StringUtils.isEmpty(msgId)) {
                continue;
            }
            try {
                store.confirmOffline(body.getUserId(), msgId);
                store.markAcked(body.getUserId(), msgId);
                if (reliableConfig.getPendingAckRegistry() != null) {
                    reliableConfig.getPendingAckRegistry().acknowledge(body.getUserId(), msgId);
                }
                MetricsRegistry.inc("reliable.ack.confirmed");
            } catch (Exception e) {
                log.warn("confirm ACK failed, userId={}, msgId={}", body.getUserId(), msgId, e);
                MetricsRegistry.inc("reliable.ack.failed");
            }
        }
        return response(imChannelContext, ImStatus.C10022);
    }

    private static AckBody parse(ImPacket packet) {
        if (packet == null || packet.getBody() == null) {
            return null;
        }
        try {
            return JsonKit.toBean(packet.getBody(), AckBody.class);
        } catch (Exception e) {
            return null;
        }
    }

    private static ImPacket response(ImChannelContext imChannelContext, ImStatus status) throws ImException {
        RespBody respBody = new RespBody(Command.COMMAND_MESSAGE_ACK_RESP, status);
        return ProtocolManager.Converter.respPacket(respBody, imChannelContext);
    }
}
