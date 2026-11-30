package org.jim.server.cluster.bus;

import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/** 进程内消息总线：用于单进程网关/分片验证与单元测试。 */
public class LocalMessageBus implements MessageBus {

    private final ConcurrentHashMap<String, List<MessageBusListener>> listeners =
            new ConcurrentHashMap<String, List<MessageBusListener>>();

    @Override
    public void publish(String topic, MessageEnvelope envelope) {
        List<MessageBusListener> topicListeners = listeners.get(topic);
        if (topicListeners == null) {
            return;
        }
        for (MessageBusListener listener : topicListeners) {
            listener.onMessage(topic, envelope);
        }
    }

    @Override
    public Object subscribe(String topic, MessageBusListener listener) {
        List<MessageBusListener> topicListeners = listeners.get(topic);
        if (topicListeners == null) {
            List<MessageBusListener> created = new CopyOnWriteArrayList<MessageBusListener>();
            List<MessageBusListener> previous = listeners.putIfAbsent(topic, created);
            topicListeners = previous == null ? created : previous;
        }
        topicListeners.add(listener);
        return listener;
    }

    @Override
    public void unsubscribe(String topic, Object subscription) {
        List<MessageBusListener> topicListeners = listeners.get(topic);
        if (topicListeners != null && subscription != null) {
            topicListeners.remove(subscription);
        }
    }

    @Override
    public void close() {
        listeners.clear();
    }
}
