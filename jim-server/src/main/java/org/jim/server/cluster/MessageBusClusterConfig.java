package org.jim.server.cluster;

import org.apache.commons.lang3.StringUtils;
import org.jim.core.cluster.ImClusterConfig;
import org.jim.core.cluster.ImClusterVO;
import org.jim.server.cluster.bus.MessageBus;
import org.jim.server.cluster.bus.MessageBusListener;
import org.jim.server.cluster.bus.MessageEnvelope;
import org.jim.server.cluster.bus.ScaleOut;
import org.jim.server.cluster.router.ConsistentHashRouter;
import org.jim.server.metrics.MetricsRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 四期消息总线集群配置：把一期 ImClusterVO 转成 MessageEnvelope 发布，
 * 接收端按 shardKey 做一致性哈希归属过滤，再交给统一投递器。
 */
public class MessageBusClusterConfig extends ImClusterConfig {

    private static final Logger log = LoggerFactory.getLogger(MessageBusClusterConfig.class);

    private final MessageBus bus;
    private final String topic;
    private final String localNodeId;
    private final String zoneId;
    private final boolean shardingEnabled;
    private final ConsistentHashRouter router;
    private final AtomicBoolean started = new AtomicBoolean(false);
    private Object subscription;

    public MessageBusClusterConfig(MessageBus bus, String topic, String localNodeId, String zoneId,
                                   boolean shardingEnabled, ConsistentHashRouter router) {
        if (bus == null) {
            throw new IllegalArgumentException("MessageBus must not be null");
        }
        this.bus = bus;
        this.topic = topic;
        this.localNodeId = localNodeId;
        this.zoneId = zoneId;
        this.shardingEnabled = shardingEnabled;
        this.router = router;
    }

    public void start() {
        if (started.compareAndSet(false, true)) {
            subscription = bus.subscribe(topic, new MessageBusListener() {
                @Override
                public void onMessage(String receivedTopic, MessageEnvelope envelope) {
                    handle(receivedTopic, envelope);
                }
            });
            log.info("J-IM message bus subscribed: topic={}, nodeId={}, zone={}, sharding={}",
                    topic, localNodeId, zoneId, shardingEnabled);
        }
    }

    @Override
    public void send(ImClusterVO imClusterVo) {
        publish(imClusterVo);
    }

    @Override
    public void sendAsync(ImClusterVO imClusterVo) {
        // 总线发布本身即异步语义；保留同步接口避免破坏一期 ImCluster 调用方。
        publish(imClusterVo);
    }

    private void publish(ImClusterVO vo) {
        if (vo == null || vo.getPacket() == null) {
            return;
        }
        String type;
        String target;
        String shardKey;
        if (StringUtils.isNotBlank(vo.getUserId())) {
            type = MessageEnvelope.TYPE_USER;
            target = vo.getUserId();
            shardKey = target;
        } else if (StringUtils.isNotBlank(vo.getGroup())) {
            type = MessageEnvelope.TYPE_GROUP;
            target = vo.getGroup();
            shardKey = target;
        } else if (StringUtils.isNotBlank(vo.getIp())) {
            type = MessageEnvelope.TYPE_IP;
            target = vo.getIp();
            shardKey = null;
        } else if (StringUtils.isNotBlank(vo.getChannelId())) {
            type = MessageEnvelope.TYPE_CHANNEL;
            target = vo.getChannelId();
            shardKey = target;
        } else if (vo.isToAll()) {
            type = MessageEnvelope.TYPE_ALL;
            target = null;
            shardKey = null;
        } else {
            return;
        }
        MessageEnvelope envelope = MessageEnvelope.from(vo, localNodeId, zoneId, shardKey, type, target);
        bus.publish(topic, envelope);
        MetricsRegistry.inc("bus.published");
    }

    private void handle(String receivedTopic, MessageEnvelope envelope) {
        if (envelope == null) {
            return;
        }
        if (shardingEnabled && router != null && StringUtils.isNotBlank(envelope.getShardKey())) {
            String owner = router.route(envelope.getShardKey());
            if (owner != null && !owner.equals(localNodeId)) {
                MetricsRegistry.inc("bus.shard.ignored");
                return;
            }
        }
        if (ScaleOut.isPreferLocalZone() && StringUtils.isNotBlank(envelope.getZoneId())
                && !envelope.getZoneId().equals(ScaleOut.getZoneId())) {
            MetricsRegistry.inc("bus.zone.ignored");
            return;
        }
        try {
            ClusterMessageDispatcher.dispatch(envelope);
        } catch (Exception e) {
            MetricsRegistry.inc("bus.dispatch.failed");
            log.error("dispatch bus message failed: {}", e.toString(), e);
        }
    }

    public void close() {
        if (started.compareAndSet(true, false) && subscription != null) {
            bus.unsubscribe(topic, subscription);
        }
        bus.close();
    }

    public MessageBus getBus() {
        return bus;
    }

    public String getTopic() {
        return topic;
    }

    public String getLocalNodeId() {
        return localNodeId;
    }
}
