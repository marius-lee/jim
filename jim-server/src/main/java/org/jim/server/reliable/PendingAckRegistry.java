package org.jim.server.reliable;

import org.jim.core.packets.ChatBody;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 二期可靠投递：待确认登记表 + 序号去重窗口。
 *
 * <p>同时承载两类待确认：</p>
 * <ul>
 *   <li>LIVE：在线发送后等待客户端 ACK，超时由 RetryScheduler 重发；</li>
 *   <li>OFFLINE：离线消息投递后等待 ACK，ACK 到达才删除离线队列记录。</li>
 * </ul>
 *
 * <p>全部使用 ConcurrentHashMap，ACK 处理线程与重试线程可并发访问。</p>
 */
public class PendingAckRegistry {

    public static final int TYPE_LIVE = 1;
    public static final int TYPE_OFFLINE = 2;

    private final ConcurrentHashMap<String, Entry> pending = new ConcurrentHashMap<String, Entry>();
    private final ConcurrentHashMap<String, Long> seqWindow = new ConcurrentHashMap<String, Long>();

    /**
     * 登记一条待确认消息。
     */
    public void register(String userId, String msgId, Long seq, int type, ChatBody chatBody,
                         long retryIntervalMs, int maxAttempts, long ackWindowMs) {
        if (userId == null || msgId == null) {
            return;
        }
        long now = System.currentTimeMillis();
        long nextRetryAt = type == TYPE_LIVE ? now + Math.max(100L, retryIntervalMs) : now + ackWindowMs;
        Entry entry = new Entry(userId, msgId, seq, type, chatBody, 0, nextRetryAt, now + ackWindowMs, maxAttempts);
        pending.put(key(userId, msgId), entry);
    }

    /**
     * 收到 ACK：移除待确认记录并返回它（可能为空，表示重复 ACK）。
     */
    public Entry acknowledge(String userId, String msgId) {
        if (userId == null || msgId == null) {
            return null;
        }
        return pending.remove(key(userId, msgId));
    }

    /**
     * 返回到期的待确认记录，由重试worker决定重发或清理。
     */
    public List<Entry> dueEntries(long now) {
        List<Entry> result = new ArrayList<Entry>();
        for (Entry entry : pending.values()) {
            if (entry.getNextRetryAt() <= now) {
                result.add(entry);
            }
        }
        return result;
    }

    /**
     * 更新重试次数与下次重试时间；记录已被其他线程确认时不生效。
     */
    public void reschedule(Entry entry, long nextRetryAt, int attempts) {
        if (entry == null) {
            return;
        }
        String key = key(entry.getUserId(), entry.getMessageId());
        pending.computeIfPresent(key, (k, current) -> new Entry(
                current.getUserId(), current.getMessageId(), current.getSeq(), current.getType(),
                current.getChatBody(), attempts, nextRetryAt, current.getExpiresAt(), current.getMaxAttempts()));
    }

    public void remove(String userId, String msgId) {
        if (userId != null && msgId != null) {
            pending.remove(key(userId, msgId));
        }
    }

    /**
     * 应用层 seq 去重窗口；seq 为空时视为不参与去重。
     */
    public boolean acceptSeq(String userId, Long seq, long windowMs) {
        if (seq == null) {
            return true;
        }
        long now = System.currentTimeMillis();
        for (Map.Entry<String, Long> e : seqWindow.entrySet()) {
            if (e.getValue() <= now) {
                seqWindow.remove(e.getKey(), e.getValue());
            }
        }
        String key = userId == null ? String.valueOf(seq) : userId + "|seq|" + seq;
        Long previous = seqWindow.putIfAbsent(key, now + Math.max(1000L, windowMs));
        return previous == null;
    }

    public int size() {
        return pending.size();
    }

    public static String key(String userId, String msgId) {
        return (userId == null ? "" : userId) + "|" + (msgId == null ? "" : msgId);
    }

    /** 不可变登记表项，避免并发读写出现半更新状态。 */
    public static final class Entry {

        private final String userId;
        private final String msgId;
        private final Long seq;
        private final int type;
        private final ChatBody chatBody;
        private final int attempts;
        private final long nextRetryAt;
        private final long expiresAt;
        private final int maxAttempts;

        Entry(String userId, String msgId, Long seq, int type, ChatBody chatBody,
              int attempts, long nextRetryAt, long expiresAt, int maxAttempts) {
            this.userId = userId;
            this.msgId = msgId;
            this.seq = seq;
            this.type = type;
            this.chatBody = chatBody;
            this.attempts = attempts;
            this.nextRetryAt = nextRetryAt;
            this.expiresAt = expiresAt;
            this.maxAttempts = maxAttempts;
        }

        public String getUserId() {
            return userId;
        }

        public String getMessageId() {
            return msgId;
        }

        public Long getSeq() {
            return seq;
        }

        public int getType() {
            return type;
        }

        public ChatBody getChatBody() {
            return chatBody;
        }

        public int getAttempts() {
            return attempts;
        }

        public long getNextRetryAt() {
            return nextRetryAt;
        }

        public long getExpiresAt() {
            return expiresAt;
        }

        public int getMaxAttempts() {
            return maxAttempts;
        }
    }
}
