package org.jim.server.cluster.bus;

/**
 * 四期跨节点消息总线 SPI。Redis 为默认实现；Kafka/Pulsar 为可选适配器；
 * local 实现用于单进程内分片/网关验证。
 */
public interface MessageBus {

    /** 向指定 topic 发布信封。 */
    void publish(String topic, MessageEnvelope envelope);

    /** 订阅 topic；返回值可用于取消订阅。 */
    Object subscribe(String topic, MessageBusListener listener);

    /** 取消订阅。 */
    void unsubscribe(String topic, Object subscription);

    /** 关闭底层客户端；幂等。 */
    void close();
}
