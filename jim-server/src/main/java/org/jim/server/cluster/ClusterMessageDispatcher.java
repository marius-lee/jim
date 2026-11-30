package org.jim.server.cluster;

import org.apache.commons.lang3.StringUtils;
import org.jim.core.ImConst;
import org.jim.core.config.ImConfig;
import org.jim.core.ImPacket;
import org.jim.core.cluster.ImClusterVO;
import org.jim.core.packets.ChatBody;
import org.jim.server.JimServerAPI;
import org.jim.server.cluster.bus.MessageEnvelope;
import org.jim.server.cluster.bus.ScaleOut;
import org.jim.server.config.PersistenceConfig;
import org.jim.server.metrics.MetricsRegistry;
import org.jim.server.processor.chat.JdbcReliableChatProcessor;
import org.jim.server.store.ReliableMessageStore;
import org.jim.server.util.ChatKit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.tio.core.Tio;

import java.nio.charset.Charset;

/**
 * 跨节点消息统一投递器。Redis/Kafka/Pulsar/local 总线收到信封后都走这里，
 * 保证与一期 RedisClusterConfig 的 toAll/group/user/ip 语义一致。
 */
public final class ClusterMessageDispatcher {

    private static final Logger log = LoggerFactory.getLogger(ClusterMessageDispatcher.class);

    private ClusterMessageDispatcher() {
    }

    public static void dispatch(MessageEnvelope envelope) {
        if (envelope == null) {
            return;
        }
        MetricsRegistry.inc("bus.received");
        String clientId = envelope.getClientId();
        if (StringUtils.isBlank(clientId)) {
            MetricsRegistry.inc("bus.invalid");
            return;
        }
        if (ImClusterVO.CLIENT_ID.equals(clientId)) {
            MetricsRegistry.inc("bus.self.ignored");
            return;
        }
        if (ScaleOut.isPreferLocalZone() && StringUtils.isNotBlank(envelope.getZoneId())
                && !envelope.getZoneId().equals(ScaleOut.getZoneId())) {
            MetricsRegistry.inc("bus.zone.ignored");
            return;
        }
        ImPacket packet = envelope.getPacket();
        if (packet == null) {
            MetricsRegistry.inc("bus.invalid");
            return;
        }
        packet.setFromCluster(true);

        if (MessageEnvelope.TYPE_GATEWAY_CHAT.equals(envelope.getTargetType())) {
            dispatchGatewayChat(envelope, packet);
            return;
        }
        if (envelope.toClusterVO().isToAll()) {
            Tio.sendToAll(null, packet);
            return;
        }
        String type = envelope.getTargetType();
        String target = envelope.getTarget();
        if (MessageEnvelope.TYPE_GROUP.equals(type) && StringUtils.isNotBlank(target)) {
            JimServerAPI.sendToGroup(target, packet);
        } else if (MessageEnvelope.TYPE_USER.equals(type) && StringUtils.isNotBlank(target)) {
            JimServerAPI.sendToUser(target, packet);
        } else if (MessageEnvelope.TYPE_IP.equals(type) && StringUtils.isNotBlank(target)) {
            JimServerAPI.sendToIp(target, packet);
        } else if (MessageEnvelope.TYPE_CHANNEL.equals(type) && StringUtils.isNotBlank(target)) {
            // channelId 属于本节点才有意义；跨节点按 userId 兜底。
            log.debug("cluster message to channelId {} has no remote binding", target);
        } else {
            MetricsRegistry.inc("bus.invalid");
        }
    }

    /** 网关节点转发来的聊天消息：属主节点先落库/写离线队列，再投递给本地在线连接。 */
    private static void dispatchGatewayChat(MessageEnvelope envelope, ImPacket packet) {
        ChatBody chatBody = packet.getBody() == null ? null
                : ChatKit.parseChatBody(new String(packet.getBody(), Charset.forName(ImConst.CHARSET)));
        if (chatBody == null) {
            MetricsRegistry.inc("gateway.chat.invalid");
            return;
        }
        ImConfig imConfig = ImConfig.Global.get();
        if (imConfig instanceof org.jim.server.config.ImServerConfig) {
            PersistenceConfig persistenceConfig = ((org.jim.server.config.ImServerConfig) imConfig).getPersistenceConfig();
            ReliableMessageStore store = persistenceConfig == null ? null : persistenceConfig.getMessageStore();
            if (store != null) {
                new JdbcReliableChatProcessor(store).process(null, chatBody);
                MetricsRegistry.inc("gateway.chat.persisted");
            }
        }
        if (org.jim.core.packets.ChatType.CHAT_TYPE_PRIVATE.getNumber() == intValue(chatBody.getChatType())) {
            JimServerAPI.sendToUser(chatBody.getTo(), packet);
        } else if (org.jim.core.packets.ChatType.CHAT_TYPE_PUBLIC.getNumber() == intValue(chatBody.getChatType())) {
            JimServerAPI.sendToGroup(chatBody.getGroupId(), packet);
        } else {
            MetricsRegistry.inc("gateway.chat.invalid");
        }
    }

    private static int intValue(Integer value) {
        return value == null ? -1 : value.intValue();
    }
}
