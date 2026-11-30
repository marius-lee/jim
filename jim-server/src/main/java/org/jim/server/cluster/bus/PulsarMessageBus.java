package org.jim.server.cluster.bus;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Pulsar 消息总线适配器。与 Kafka 适配器一样不强制引入客户端依赖：
 * 只有 jim.cluster.bus.type=pulsar 且 classpath 含 pulsar-client 时才可构造。
 */
public class PulsarMessageBus implements MessageBus {

    private static final Logger log = LoggerFactory.getLogger(PulsarMessageBus.class);
    private static final String PULSAR_MISSING =
            "pulsar-client is not on the classpath; add it before setting jim.cluster.bus.type=pulsar";

    private final Object client;
    private final Object producer;
    private final Method producerSend;
    private final String subscription;
    private final Map<String, ExecutorService> consumers = new ConcurrentHashMap<String, ExecutorService>();
    private final AtomicBoolean closed = new AtomicBoolean(false);

    public PulsarMessageBus(String topic, Properties properties) {
        Properties props = properties == null ? new Properties() : properties;
        String serviceUrl = props.getProperty("pulsar.serviceUrl", "pulsar://127.0.0.1:6650");
        this.subscription = props.getProperty("pulsar.subscription", "jim-" + topic);
        try {
            Class<?> clientClass = Class.forName("org.apache.pulsar.client.api.PulsarClient");
            Object builder = clientClass.getMethod("builder").invoke(null);
            builder.getClass().getMethod("serviceUrl", String.class).invoke(builder, serviceUrl);
            String auth = props.getProperty("pulsar.authentication");
            String authParams = props.getProperty("pulsar.authParams");
            if (auth != null && authParams != null) {
                builder.getClass().getMethod("authentication", String.class, String.class)
                        .invoke(builder, auth, authParams);
            }
            this.client = builder.getClass().getMethod("build").invoke(builder);

            Object producerBuilder = client.getClass().getMethod("newProducer").invoke(client);
            producerBuilder.getClass().getMethod("topic", String.class).invoke(producerBuilder, topic);
            this.producer = producerBuilder.getClass().getMethod("create").invoke(producerBuilder);
            Class<?> producerClass = Class.forName("org.apache.pulsar.client.api.Producer");
            this.producerSend = producerClass.getMethod("send", byte[].class);
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException(PULSAR_MISSING, e);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("failed to initialize Pulsar producer", e);
        }
    }

    /** Pulsar producer 绑定在构造时配置的 topic，busTopic 参数仅用于 SPI 兼容。 */
    @Override
    public void publish(String busTopic, MessageEnvelope envelope) {
        try {
            producerSend.invoke(producer, envelope.toJsonBytes());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("publish to Pulsar failed", e);
        }
    }

    /** 向配置时绑定的 topic 发布。 */
    public void publish(MessageEnvelope envelope) {
        publish(null, envelope);
    }

    @Override
    public Object subscribe(final String busTopic, final MessageBusListener listener) {
        final ExecutorService executor = Executors.newSingleThreadExecutor(new ThreadFactory() {
            @Override
            public Thread newThread(Runnable r) {
                Thread thread = new Thread(r, "jim-pulsar-bus-" + busTopic);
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
                    Object consumerBuilder = client.getClass().getMethod("newConsumer").invoke(client);
                    consumerBuilder.getClass().getMethod("topic", String.class).invoke(consumerBuilder, busTopic);
                    consumerBuilder.getClass().getMethod("subscriptionName", String.class)
                            .invoke(consumerBuilder, subscription);
                    consumer = consumerBuilder.getClass().getMethod("subscribe").invoke(consumerBuilder);
                    Method receive = consumer.getClass().getMethod("receive");
                    while (!closed.get() && !Thread.currentThread().isInterrupted()) {
                        Object message = receive.invoke(consumer);
                        if (message == null) {
                            continue;
                        }
                        Object value = message.getClass().getMethod("getValue").invoke(message);
                        if (value instanceof byte[]) {
                            listener.onMessage(busTopic, MessageEnvelope.fromJsonBytes((byte[]) value));
                        }
                        try {
                            Object messageId = message.getClass().getMethod("getMessageId").invoke(message);
                            consumer.getClass().getMethod("acknowledge", Class.forName("org.apache.pulsar.client.api.MessageId"))
                                    .invoke(consumer, messageId);
                        } catch (Exception e) {
                            log.debug("Pulsar acknowledge failed: {}", e.toString());
                        }
                    }
                } catch (Exception e) {
                    log.error("Pulsar consumer loop failed: {}", e.toString(), e);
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
        closeQuietly(client);
    }

    private static void closeQuietly(Object target) {
        if (target == null) {
            return;
        }
        try {
            target.getClass().getMethod("close").invoke(target);
        } catch (Exception e) {
            log.debug("close Pulsar client failed: {}", e.toString());
        }
    }
}
