package org.jim.server.governance;

import org.jim.server.metrics.MetricsRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.tio.core.ChannelContext;
import org.tio.core.Tio;
import org.tio.core.TioConfig;
import org.tio.utils.lock.ReadLockHandler;
import org.tio.utils.lock.SetWithLock;

import java.util.HashSet;
import java.util.Set;

/**
 * 三期优雅停机：在 t-io 硬停之前主动关闭所有连接并等待客户端断开，
 * 避免 channelGroup.shutdownNow() 直接丢弃在途消息。
 */
public final class GracefulShutdown {

    private static final Logger log = LoggerFactory.getLogger(GracefulShutdown.class);

    private GracefulShutdown() {
    }

    /** 返回超时后仍未关闭的连接数；0 表示排空完成。 */
    public static int drain(TioConfig tioConfig, long timeoutMs) {
        if (tioConfig == null) {
            return 0;
        }
        final Set<ChannelContext> snapshot = new HashSet<ChannelContext>();
        SetWithLock<ChannelContext> all = Tio.getAll(tioConfig);
        if (all != null) {
            all.handle(new ReadLockHandler<Set<ChannelContext>>() {
                @Override
                public void handler(Set<ChannelContext> contexts) {
                    snapshot.addAll(contexts);
                }
            });
        }
        if (snapshot.isEmpty()) {
            return 0;
        }
        log.info("graceful shutdown: closing {} connections, timeout={}ms", snapshot.size(), timeoutMs);
        for (ChannelContext context : snapshot) {
            try {
                Tio.close(context, "server shutting down");
            } catch (Exception e) {
                log.warn("close connection failed: {}", e.toString());
            }
        }
        long deadline = System.currentTimeMillis() + Math.max(0L, timeoutMs);
        int remaining = snapshot.size();
        while (remaining > 0 && System.currentTimeMillis() < deadline) {
            try {
                Thread.sleep(50L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
            remaining = connectionCount(tioConfig);
        }
        MetricsRegistry.inc("graceful.connections.closed");
        if (remaining > 0) {
            MetricsRegistry.inc("graceful.timeout");
            log.warn("graceful shutdown timed out with {} connections remaining", remaining);
        }
        return remaining;
    }

    private static int connectionCount(TioConfig tioConfig) {
        SetWithLock<ChannelContext> all = Tio.getAll(tioConfig);
        return all == null ? 0 : all.size();
    }
}
