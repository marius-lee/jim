package org.jim.server.reliable;

import com.alibaba.fastjson.JSONObject;
import org.jim.core.ImChannelContext;
import org.jim.core.ImPacket;
import org.jim.core.packets.ChatBody;
import org.jim.core.packets.Command;
import org.jim.core.packets.RespBody;
import org.jim.server.JimServerAPI;
import org.jim.server.config.ReliableConfig;
import org.jim.server.metrics.MetricsRegistry;
import org.jim.server.store.ReliableMessageStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * 二期可靠投递：在线消息 ACK 超时重发 worker。
 *
 * <p>只在 jim.reliable.retry.enabled=true 时启动；默认不运行。
 * 重发生成新的应用层 seq（extras.seq），不复用 t-io synSeq。
 * 超过最大重试次数或对方已离线时，转为离线队列投递。</p>
 */
public class RetryScheduler {

    private static final Logger log = LoggerFactory.getLogger(RetryScheduler.class);

    private final ReliableConfig config;
    private final PendingAckRegistry registry;
    private final ReliableMessageStore messageStore;

    private ScheduledExecutorService executor;

    public RetryScheduler(ReliableConfig config, PendingAckRegistry registry, ReliableMessageStore messageStore) {
        if (config == null || registry == null) {
            throw new IllegalArgumentException("config and registry must not be null");
        }
        this.config = config;
        this.registry = registry;
        this.messageStore = messageStore;
    }

    public synchronized void start() {
        if (executor != null || !config.isRetryEnabled()) {
            return;
        }
        long interval = Math.max(100L, config.getRetryIntervalMs());
        executor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread thread = new Thread(r, "jim-reliable-retry");
            thread.setDaemon(true);
            return thread;
        });
        executor.scheduleWithFixedDelay(() -> {
            try {
                retryOnce();
            } catch (Throwable t) {
                log.error("reliable retry worker failed", t);
            }
        }, interval, interval, TimeUnit.MILLISECONDS);
        log.info("J-IM reliable retry worker started, interval={}ms, maxAttempts={}",
                interval, config.getRetryMaxAttempts());
    }

    public synchronized void stop() {
        if (executor == null) {
            return;
        }
        executor.shutdownNow();
        executor = null;
    }

    /** 单轮重试，便于测试与排查。 */
    void retryOnce() {
        long now = System.currentTimeMillis();
        for (PendingAckRegistry.Entry entry : registry.dueEntries(now)) {
            if (entry.getType() == PendingAckRegistry.TYPE_LIVE) {
                retryLive(entry, now);
            } else {
                // 离线消息在 ACK 窗口内未确认：仅清理待确认状态，消息仍留在离线队列，客户端可再次拉取。
                registry.remove(entry.getUserId(), entry.getMessageId());
                MetricsRegistry.inc("reliable.offline.ack.expired");
            }
        }
    }

    private void retryLive(PendingAckRegistry.Entry entry, long now) {
        List<ImChannelContext> contexts = JimServerAPI.getByUserId(entry.getUserId());
        if (contexts == null || contexts.isEmpty()) {
            enqueueOffline(entry);
            return;
        }

        long seq = ReliableSequence.next();
        ImPacket packet = buildPacket(entry.getChatBody(), seq);
        boolean sent = false;
        for (ImChannelContext context : contexts) {
            try {
                sent |= JimServerAPI.send(context, packet);
            } catch (Exception e) {
                log.warn("retry send failed, userId={}, msgId={}", entry.getUserId(), entry.getMessageId(), e);
            }
        }
        if (!sent) {
            enqueueOffline(entry);
            return;
        }

        MetricsRegistry.inc("reliable.retry.sent");
        int attempts = entry.getAttempts() + 1;
        if (attempts >= Math.max(1, config.getRetryMaxAttempts())) {
            enqueueOffline(entry);
            return;
        }
        registry.reschedule(entry, now + Math.max(100L, config.getRetryIntervalMs()), attempts);
    }

    private void enqueueOffline(PendingAckRegistry.Entry entry) {
        if (messageStore != null && entry.getChatBody() != null) {
            try {
                messageStore.enqueue(entry.getUserId(), entry.getChatBody());
                MetricsRegistry.inc("reliable.retry.offline.enqueue");
            } catch (Exception e) {
                log.warn("enqueue retried message failed, userId={}, msgId={}",
                        entry.getUserId(), entry.getMessageId(), e);
            }
        }
        registry.remove(entry.getUserId(), entry.getMessageId());
        MetricsRegistry.inc("reliable.retry.exhausted");
    }

    private static ImPacket buildPacket(ChatBody source, long seq) {
        JSONObject extras = source.getExtras() == null
                ? new JSONObject()
                : new JSONObject(source.getExtras());
        extras.put("seq", seq);

        ChatBody body = ChatBody.newBuilder()
                .setId(source.getId())
                .from(source.getFrom())
                .to(source.getTo())
                .chatType(source.getChatType())
                .msgType(source.getMsgType())
                .content(source.getContent())
                .groupId(source.getGroupId())
                .setCreateTime(source.getCreateTime())
                .setCmd(Command.COMMAND_CHAT_REQ.getNumber())
                .extras(extras)
                .build();
        return new ImPacket(Command.COMMAND_CHAT_REQ, new RespBody(Command.COMMAND_CHAT_REQ, body).toByte());
    }
}
