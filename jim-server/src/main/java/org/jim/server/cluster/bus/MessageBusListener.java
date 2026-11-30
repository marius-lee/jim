package org.jim.server.cluster.bus;

/** 消息总线接收回调。 */
public interface MessageBusListener {

    void onMessage(String topic, MessageEnvelope envelope);
}
