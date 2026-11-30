package org.jim.server.cluster.bus;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.Collections;
import java.util.Iterator;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Kafka 消息总线适配器。项目不强制依赖 kafka-clients：
 * 只有在 jim.cluster.bus.type=kafka 且 classpath 中存在 kafka-clients 时才可构造，
 * 否则抛出带明确提示的异常。序列化使用 MessageEnvelope JSON（cmd + body），不改 TCP/WS 包格式。
 */
public class KafkaMessageBus implements MessageBus {

    private static final Logger log = LoggerFactory.getLogger(KafkaMessageBus.class);
    private static final String KAFKA_MISSING =
            "kafka-clients is not on the classpath; add it before setting jim.cluster.bus.type=kafka";

    private final String topic;
    private final Properties producerProperties;
    private final Properties consumerProperties;
    private final Object producer;
    private final Method producerSend;
    private final Constructor<?> producerRecordConstructor;
    private final Map<String, ExecutorService> consumers = new ConcurrentHashMap<String, ExecutorService>();
    private final AtomicBoolean closed = new AtomicBoolean(false);

    public KafkaMessageBus(String topic, Properties properties) {
        this.topic = topic;
        this.producerProperties = copy(properties);
        if (!producerProperties.containsKey("bootstrap.servers")) {
            producerProperties.setProperty("bootstrap.servers", "127.0.0.1:9092");
        }
        producerProperties.setProperty("key.serializer", "org.apache.kafka.common.serialization.StringSerializer");
        producerProperties.setProperty("value.serializer", "org.apache.kafka.common.serialization.ByteArraySerializer");

        this.consumerProperties = copy(properties);
        if (!consumerProperties.containsKey("bootstrap.servers")) {
            consumerProperties.setProperty("bootstrap.servers", "127.0.0.1:9092");
        }
        consumerProperties.setProperty("key.deserializer", "org.apache.kafka.common.serialization.StringDeserializer");
        consumerProperties.setProperty("value.deserializer", "org.apache.kafka.common.serialization.ByteArrayDeserializer");
        if (!consumerProperties.containsKey("group.id")) {
            consumerProperties.setProperty("group.id", "jim-" + topic);
        }
        if (!consumerProperties.containsKey("auto.offset.reset")) {
            consumerProperties.setProperty("auto.offset.reset", "latest");
        }

        try {
            Class<?> producers = Class.forName("org.apache.kafka.clients.producer.KafkaProducer");
            Class<?> recordClass = Class.forName("org.apache.kafka.clients.producer.ProducerRecord");
            this.producer = producers.getConstructor(Properties.class).newInstance(producerProperties);
            this.producerSend = producers.getMethod("send", recordClass);
            this.producerRecordConstructor = recordClass.getConstructor(String.class, Object.class, Object.class);
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException(KAFKA_MISSING, e);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("failed to initialize Kafka producer", e);
        }
    }

    @Override
    public void publish(String busTopic, MessageEnvelope envelope) {
        try {
            Object record = producerRecordConstructor.newInstance(busTopic, null, envelope.toJsonBytes());
            producerSend.invoke(producer, record);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("publish to Kafka failed", e);
        }
    }

    @Override
    public Object subscribe(final String busTopic, final MessageBusListener listener) {
        final ExecutorService executor = Executors.newSingleThreadExecutor(new ThreadFactory() {
            @Override
            public Thread newThread(Runnable r) {
                Thread thread = new Thread(r, "jim-kafka-bus-" + busTopic);
                thread.setDaemon(true);
                return thread;
            }
        });
        consumers.put(busTopic, executor);
        executor.execute(new Runnable() {
            @Override
            public void run() {
                Object consumer = null;
                try {
                    Class<?> consumerClass = Class.forName("org.apache.kafka.clients.consumer.KafkaConsumer");
                    consumer = consumerClass.getConstructor(Properties.class).newInstance(consumerProperties);
                    Method subscribe = consumerClass.getMethod("subscribe", Collection.class);
                    subscribe.invoke(consumer, Collections.singletonList(busTopic));
                    Method poll = consumerClass.getMethod("poll", long.class);
                    while (!closed.get() && !Thread.currentThread().isInterrupted()) {
                        Object records = poll.invoke(consumer, Long.valueOf(1000L));
                        if (records == null) {
                            continue;
                        }
                        Iterator<?> iterator = (Iterator<?>) records.getClass().getMethod("iterator").invoke(records);
                        while (iterator.hasNext()) {
                            Object record = iterator.next();
                            Object value = record.getClass().getMethod("value").invoke(record);
                            if (value instanceof byte[]) {
                                listener.onMessage(busTopic, MessageEnvelope.fromJsonBytes((byte[]) value));
                            }
                        }
                    }
                } catch (ClassNotFoundException e) {
                    log.error(KAFKA_MISSING, e);
                } catch (Exception e) {
                    log.error("Kafka consumer loop failed: {}", e.toString(), e);
                } finally {
                    closeQuietly(consumer);
                }
            }
        });
        return executor;
    }

    @Override
    public void unsubscribe(String busTopic, Object subscription) {
        ExecutorService executor = consumers.remove(busTopic);
        if (executor != null) {
            executor.shutdownNow();
        }
    }

    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        for (ExecutorService executor : consumers.values()) {
            executor.shutdownNow();
        }
        consumers.clear();
        closeQuietly(producer);
    }

    public String getTopic() {
        return topic;
    }

    private static void closeQuietly(Object client) {
        if (client == null) {
            return;
        }
        try {
            client.getClass().getMethod("close").invoke(client);
        } catch (Exception e) {
            log.debug("close Kafka client failed: {}", e.toString());
        }
    }

    private static Properties copy(Properties source) {
        Properties result = new Properties();
        if (source != null) {
            result.putAll(source);
        }
        return result;
    }
}
