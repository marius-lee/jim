package org.jim.server.config;

import org.jim.server.reliable.PendingAckRegistry;

/**
 * 二期可靠投递配置。全部默认关闭，回滚只需把开关改回 false。
 *
 * <p>enabled 是总开关；ackEnabled/retryEnabled/readReceiptEnabled 为子开关。
 * offlineAckDeleteEnabled=true 时，离线消息不再「拉取即删除」，而是收到 cmd=21 ACK 后删除。</p>
 */
public class ReliableConfig {

    private boolean enabled = false;
    private boolean ackEnabled = false;
    private boolean retryEnabled = false;
    private boolean readReceiptEnabled = false;
    private boolean offlineAckDeleteEnabled = false;

    private int retryIntervalMs = 3000;
    private int retryMaxAttempts = 3;
    private int ackWindowSeconds = 300;

    /** 运行时登记表，不参与配置序列化。 */
    private transient PendingAckRegistry pendingAckRegistry;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public boolean isAckEnabled() {
        return ackEnabled;
    }

    public void setAckEnabled(boolean ackEnabled) {
        this.ackEnabled = ackEnabled;
    }

    public boolean isRetryEnabled() {
        return retryEnabled;
    }

    public void setRetryEnabled(boolean retryEnabled) {
        this.retryEnabled = retryEnabled;
    }

    public boolean isReadReceiptEnabled() {
        return readReceiptEnabled;
    }

    public void setReadReceiptEnabled(boolean readReceiptEnabled) {
        this.readReceiptEnabled = readReceiptEnabled;
    }

    public boolean isOfflineAckDeleteEnabled() {
        return offlineAckDeleteEnabled;
    }

    public void setOfflineAckDeleteEnabled(boolean offlineAckDeleteEnabled) {
        this.offlineAckDeleteEnabled = offlineAckDeleteEnabled;
    }

    public int getRetryIntervalMs() {
        return retryIntervalMs;
    }

    public void setRetryIntervalMs(int retryIntervalMs) {
        this.retryIntervalMs = retryIntervalMs;
    }

    public int getRetryMaxAttempts() {
        return retryMaxAttempts;
    }

    public void setRetryMaxAttempts(int retryMaxAttempts) {
        this.retryMaxAttempts = retryMaxAttempts;
    }

    public int getAckWindowSeconds() {
        return ackWindowSeconds;
    }

    public void setAckWindowSeconds(int ackWindowSeconds) {
        this.ackWindowSeconds = ackWindowSeconds;
    }

    public PendingAckRegistry getPendingAckRegistry() {
        return pendingAckRegistry;
    }

    public void setPendingAckRegistry(PendingAckRegistry pendingAckRegistry) {
        this.pendingAckRegistry = pendingAckRegistry;
    }

    public boolean acceptSeq(String userId, Long seq) {
        if (pendingAckRegistry == null) {
            return true;
        }
        return pendingAckRegistry.acceptSeq(userId, seq, ackWindowSeconds * 1000L);
    }
}
