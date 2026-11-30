package org.jim.server.governance;

import org.jim.core.utils.Prop;
import org.jim.server.metrics.MetricsRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 三期配置中心雏形：轮询配置文件最后修改时间，变化后通过独立 Prop 实例重新加载，
 * 不调用 PropUtil.clear()，因此不会影响其他模块已缓存的配置。
 *
 * <p>默认关闭；仅刷新增量 runtime key，不重建 DataSource/集群连接等重资源。</p>
 */
public class ConfigReloader {

    public interface Listener {
        void onReload(Prop properties);
    }

    private static final Logger log = LoggerFactory.getLogger(ConfigReloader.class);

    private final File file;
    private final long intervalMs;
    private final Listener listener;
    private final AtomicBoolean started = new AtomicBoolean(false);
    private final ScheduledExecutorService executor;
    private volatile long lastModified;

    public ConfigReloader(String filePath, long intervalMs, Listener listener) {
        if (filePath == null || filePath.length() == 0) {
            throw new IllegalArgumentException("config reload file is blank");
        }
        this.file = new File(filePath);
        if (!this.file.isFile()) {
            throw new IllegalArgumentException("config reload file not found: " + filePath);
        }
        this.intervalMs = Math.max(1000L, intervalMs);
        this.listener = listener;
        this.lastModified = this.file.lastModified();
        this.executor = Executors.newSingleThreadScheduledExecutor(new ThreadFactory() {
            @Override
            public Thread newThread(Runnable r) {
                Thread thread = new Thread(r, "jim-config-reload");
                thread.setDaemon(true);
                return thread;
            }
        });
    }

    public void start() {
        if (started.compareAndSet(false, true)) {
            executor.scheduleWithFixedDelay(new Runnable() {
                @Override
                public void run() {
                    try {
                        reloadIfChanged();
                    } catch (Throwable t) {
                        log.warn("config reload failed: {}", t.toString());
                    }
                }
            }, intervalMs, intervalMs, TimeUnit.MILLISECONDS);
            log.info("J-IM config reload enabled: {} ({}ms)", file, intervalMs);
        }
    }

    /** 供测试与手工触发使用；返回是否发生了重载。 */
    public boolean reloadIfChanged() {
        long modified = file.lastModified();
        if (modified == lastModified) {
            return false;
        }
        Prop prop = new Prop(file);
        lastModified = modified;
        if (listener != null) {
            listener.onReload(prop);
        }
        MetricsRegistry.inc("config.reload");
        log.info("J-IM config reloaded from {}", file);
        return true;
    }

    public void stop() {
        if (started.compareAndSet(true, false)) {
            executor.shutdownNow();
        }
    }
}
