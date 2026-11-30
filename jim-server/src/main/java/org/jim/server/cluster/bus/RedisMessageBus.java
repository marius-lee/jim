package org.jim.server.cluster.bus;

import org.redisson.api.RTopic;
import org.redisson.api.RedissonClient;
import org.redisson.api.listener.MessageListener;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/** 基于 Redisson RTopic 的消息总线；与一期 J-IM 内置集群使用同一 Redis，默认适配器。 */
public class RedisMessageBus implements MessageBus {

    private static final Logger log = LoggerFactory.getLogger(RedisMessageBus.class);

    private final RedissonClient redissonClient;
    private final Map<String, Integer> listenerIds = new ConcurrentHashMap<String, Integer>();
    private final AtomicBoolean closed = new AtomicBoolean(false);

    public RedisMessageBus(RedissonClient redissonClient) {
        if (redissonClient == null) {
            throw new IllegalArgumentException("RedissonClient must not be null");
        }
        this.redissonClient = redissonClient;
    }

    @Override
    public void publish(String topic, MessageEnvelope envelope) {
        RTopic<MessageEnvelope> rTopic = redissonClient.getTopic(topic);
        rTopic.publish(envelope);
    }

    @Override
    public Object subscribe(String topic, final MessageBusListener listener) {
        RTopic<MessageEnvelope> rTopic = redissonClient.getTopic(topic);
        final int listenerId = rTopic.addListener(new MessageListener<MessageEnvelope>() {
            @Override
            public void onMessage(String channel, MessageEnvelope envelope) {
                listener.onMessage(channel, envelope);
            }
        });
        listenerIds.put(topic, Integer.valueOf(listenerId));
        return Integer.valueOf(listenerId);
    }

    @Override
    public void unsubscribe(String topic, Object subscription) {
        RTopic<MessageEnvelope> rTopic = redissonClient.getTopic(topic);
        if (subscription instanceof Integer) {
            rTopic.removeListener(((Integer) subscription).intValue());
        } else {
            rTopic.removeAllListeners();
        }
        listenerIds.remove(topic);
    }

    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        for (Map.Entry<String, Integer> entry : listenerIds.entrySet()) {
            try {
                RTopic<MessageEnvelope> rTopic = redissonClient.getTopic(entry.getKey());
                rTopic.removeListener(entry.getValue().intValue());
            } catch (Exception e) {
                log.warn("remove redis bus listener failed: {}", e.toString());
            }
        }
        listenerIds.clear();
        // RedissonClient 由 RedissonTemplate 持有，这里不关闭，避免影响一期的 Redis 依赖。
    }
}
