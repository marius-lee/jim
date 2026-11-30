package org.jim.server.cluster.bus;

import org.jim.core.cache.redis.RedissonTemplate;
import org.jim.server.config.ScaleOutConfig;

import java.util.Properties;

/** 根据 jim.cluster.bus.type 创建消息总线适配器。 */
public final class MessageBusFactory {

    private MessageBusFactory() {
    }

    public static MessageBus create(ScaleOutConfig config) {
        if (config == null || !config.isBusEnabled()) {
            return null;
        }
        String type = config.getBusType() == null ? "" : config.getBusType().trim().toLowerCase();
        Properties properties = config.getBusProperties() == null ? new Properties() : config.getBusProperties();
        if (ScaleOutConfig.BUS_TYPE_REDIS.equals(type)) {
            try {
                return new RedisMessageBus(RedissonTemplate.me().getRedissonClient());
            } catch (Exception e) {
                throw new IllegalStateException("failed to initialize Redis message bus", e);
            }
        }
        if (ScaleOutConfig.BUS_TYPE_KAFKA.equals(type)) {
            return new KafkaMessageBus(config.getBusTopic(), properties);
        }
        if (ScaleOutConfig.BUS_TYPE_PULSAR.equals(type)) {
            return new PulsarMessageBus(config.getBusTopic(), properties);
        }
        if (ScaleOutConfig.BUS_TYPE_LOCAL.equals(type)) {
            return new LocalMessageBus();
        }
        throw new IllegalArgumentException("unsupported jim.cluster.bus.type: " + type);
    }
}
