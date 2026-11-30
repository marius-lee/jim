package org.jim.server.processor.chat;

import org.jim.core.ImChannelContext;
import org.jim.core.cluster.ImClusterVO;
import org.jim.core.packets.ChatBody;
import org.jim.core.packets.ChatType;
import org.jim.core.packets.Command;
import org.jim.core.packets.Message;
import org.jim.server.cluster.bus.MessageEnvelope;
import org.jim.server.cluster.bus.ScaleOut;
import org.jim.server.metrics.MetricsRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 四期独立网关处理器：网关节点不落库、不持有业务连接，
 * 把聊天消息按 userId/groupId 经总线转发给分片属主节点处理。
 */
public class GatewayChatProcessor extends BaseAsyncChatMessageProcessor {

    private static final Logger log = LoggerFactory.getLogger(GatewayChatProcessor.class);

    @Override
    public void process(ImChannelContext imChannelContext, Message message) {
        if (!(message instanceof ChatBody)) {
            return;
        }
        ChatBody chatBody = (ChatBody) message;
        boolean group = ChatType.CHAT_TYPE_PUBLIC.getNumber() == intValue(chatBody.getChatType());
        String target = group ? chatBody.getGroupId() : chatBody.getTo();
        if (target == null || target.length() == 0) {
            MetricsRegistry.inc("gateway.chat.invalid");
            return;
        }
        if (ScaleOut.bus() == null) {
            MetricsRegistry.inc("gateway.chat.noBus");
            log.error("gateway mode enabled but no MessageBus is configured");
            return;
        }
        MessageEnvelope envelope = new MessageEnvelope();
        envelope.setClientId(ImClusterVO.CLIENT_ID);
        envelope.setNodeId(ScaleOut.localNodeId());
        envelope.setZoneId(ScaleOut.getZoneId());
        envelope.setShardKey(target);
        envelope.setTargetType(MessageEnvelope.TYPE_GATEWAY_CHAT);
        envelope.setTarget(target);
        envelope.setCmd(Command.COMMAND_CHAT_REQ.getNumber());
        envelope.setBody(chatBody.toByte());
        ScaleOut.bus().publish(ScaleOut.config().getBusTopic(), envelope);
        MetricsRegistry.inc("gateway.chat.forwarded");
    }

    @Override
    protected void doProcess(ChatBody chatBody, ImChannelContext imChannelContext) {
        // 网关不本地处理消息；实际落库与投递由属主节点的 ClusterMessageDispatcher 完成。
    }

    private static int intValue(Integer value) {
        return value == null ? -1 : value.intValue();
    }
}
