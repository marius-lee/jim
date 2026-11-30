package org.jim.server.pool;

import org.jim.server.metrics.MetricsRegistry;

import javax.sql.DataSource;
import java.io.PrintWriter;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.sql.Statement;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.logging.Logger;

/**
 * 内置轻量 JDBC 连接池。三期默认关闭；开启后替代 DriverManager 直连，
 * 不引入 Druid/HikariCP 依赖，也允许业务通过 PoolConfig.dataSource 注入自有池。
 *
 * <p>连接通过动态代理包装：调用 close() 时归还池中而不是真正关闭。
 * 池的 active/idle/max 会写入 MetricsRegistry，可由 /api/admin/prometheus 抓取。</p>
 */
public class SimpleConnectionPool implements DataSource {

    private final String url;
    private final String user;
    private final String password;
    private final int maxActive;
    private final int minIdle;
    private final long maxWaitMillis;
    private final String validationQuery;
    private final LinkedBlockingQueue<PooledConnection> idle = new LinkedBlockingQueue<PooledConnection>();
    private final Object lock = new Object();

    private int active;
    private volatile boolean closed;
    private int loginTimeout;
    private PrintWriter logWriter;

    public SimpleConnectionPool(String url, String user, String password, int maxActive, int minIdle,
                                long maxWaitMillis, String validationQuery) throws SQLException {
        if (url == null || url.length() == 0) {
            throw new SQLException("jim.jdbc.url is not configured");
        }
        this.url = url;
        this.user = user;
        this.password = password;
        this.maxActive = Math.max(1, maxActive);
        this.minIdle = Math.max(0, Math.min(minIdle, this.maxActive));
        this.maxWaitMillis = Math.max(1L, maxWaitMillis);
        this.validationQuery = validationQuery == null ? "" : validationQuery.trim();
        for (int i = 0; i < this.minIdle; i++) {
            idle.offer(newPooledConnection());
        }
        publishGauges();
    }

    @Override
    public Connection getConnection() throws SQLException {
        return borrow();
    }

    @Override
    public Connection getConnection(String username, String password) throws SQLException {
        if ((username == null ? "" : username).equals(this.user == null ? "" : this.user)
                && (password == null ? "" : password).equals(this.password == null ? "" : this.password)) {
            return borrow();
        }
        return DriverManager.getConnection(url, username, password);
    }

    private Connection borrow() throws SQLException {
        if (closed) {
            throw new SQLException("connection pool is closed");
        }
        long deadline = System.currentTimeMillis() + maxWaitMillis;
        synchronized (lock) {
            while (true) {
                if (closed) {
                    throw new SQLException("connection pool is closed");
                }
                PooledConnection pooled = idle.poll();
                if (pooled != null) {
                    if (isValid(pooled.proxy)) {
                        active++;
                        publishGauges();
                        return pooled.proxy;
                    }
                    destroy(pooled);
                    continue;
                }
                if (active < maxActive) {
                    active++;
                    try {
                        Connection proxy = newPooledConnection().proxy;
                        publishGauges();
                        return proxy;
                    } catch (SQLException e) {
                        active--;
                        publishGauges();
                        throw e;
                    }
                }
                long remain = deadline - System.currentTimeMillis();
                if (remain <= 0L) {
                    throw new SQLException("timeout waiting for pooled connection, maxWaitMillis=" + maxWaitMillis);
                }
                try {
                    lock.wait(remain);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new SQLException("interrupted while waiting for pooled connection", e);
                }
            }
        }
    }

    private PooledConnection newPooledConnection() throws SQLException {
        Connection real = DriverManager.getConnection(url, user, password);
        PooledConnection holder = new PooledConnection(real);
        Connection proxy = (Connection) Proxy.newProxyInstance(Connection.class.getClassLoader(),
                new Class<?>[]{Connection.class}, new PoolInvocationHandler(holder));
        holder.proxy = proxy;
        return holder;
    }

    private boolean isValid(Connection connection) {
        try {
            if (connection.isClosed()) {
                return false;
            }
            if (validationQuery.length() == 0) {
                return true;
            }
            Statement statement = connection.createStatement();
            try {
                statement.execute(validationQuery);
                return true;
            } finally {
                statement.close();
            }
        } catch (SQLException e) {
            MetricsRegistry.inc("db.pool.validation.failed");
            return false;
        }
    }

    private void release(PooledConnection pooled) {
        if (pooled == null || pooled.returned) {
            return;
        }
        pooled.returned = true;
        boolean reuse = false;
        synchronized (lock) {
            if (!closed && isValid(pooled.proxy)) {
                pooled.returned = false;
                idle.offer(pooled);
                reuse = true;
            }
            if (!reuse) {
                destroy(pooled);
            }
            publishGauges();
            lock.notifyAll();
        }
    }

    private void destroy(PooledConnection pooled) {
        if (pooled.retired) {
            return;
        }
        pooled.retired = true;
        try {
            pooled.delegate.close();
        } catch (SQLException e) {
            MetricsRegistry.inc("db.pool.close.failed");
        } finally {
            active--;
            if (active < 0) {
                active = 0;
            }
        }
    }

    /** 关闭池并释放所有空闲连接；已借出的连接在归还时关闭。 */
    public void close() {
        closed = true;
        synchronized (lock) {
            PooledConnection pooled;
            while ((pooled = idle.poll()) != null) {
                destroy(pooled);
            }
            publishGauges();
            lock.notifyAll();
        }
    }

    public int activeCount() {
        synchronized (lock) {
            return active;
        }
    }

    public int idleCount() {
        return idle.size();
    }

    public boolean isClosed() {
        return closed;
    }

    private void publishGauges() {
        MetricsRegistry.setGauge("db.pool.active", active);
        MetricsRegistry.setGauge("db.pool.idle", idle.size());
        MetricsRegistry.setGauge("db.pool.max", maxActive);
    }

    @Override
    public PrintWriter getLogWriter() {
        return logWriter;
    }

    @Override
    public void setLogWriter(PrintWriter out) {
        this.logWriter = out;
    }

    @Override
    public void setLoginTimeout(int seconds) {
        this.loginTimeout = seconds;
        DriverManager.setLoginTimeout(seconds);
    }

    @Override
    public int getLoginTimeout() {
        return loginTimeout;
    }

    @Override
    public Logger getParentLogger() throws SQLFeatureNotSupportedException {
        throw new SQLFeatureNotSupportedException();
    }

    @Override
    public <T> T unwrap(Class<T> iface) throws SQLException {
        if (iface.isInstance(this)) {
            return iface.cast(this);
        }
        throw new SQLException("not a wrapper for " + iface);
    }

    @Override
    public boolean isWrapperFor(Class<?> iface) {
        return iface.isInstance(this);
    }

    private final class PoolInvocationHandler implements InvocationHandler {
        private final PooledConnection holder;

        private PoolInvocationHandler(PooledConnection holder) {
            this.holder = holder;
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            String name = method.getName();
            if ("close".equals(name)) {
                release(holder);
                return null;
            }
            if ("isClosed".equals(name)) {
                return Boolean.valueOf(holder.retired);
            }
            if ("equals".equals(name)) {
                return Boolean.valueOf(proxy == args[0]);
            }
            if ("hashCode".equals(name)) {
                return Integer.valueOf(System.identityHashCode(proxy));
            }
            if ("toString".equals(name)) {
                return "JimPooledConnection";
            }
            if ("unwrap".equals(name) && args != null && args.length == 1
                    && ((Class<?>) args[0]).isInstance(proxy)) {
                return proxy;
            }
            try {
                return method.invoke(holder.delegate, args);
            } catch (InvocationTargetException e) {
                throw e.getCause();
            }
        }
    }

    private static final class PooledConnection {
        private final Connection delegate;
        private Connection proxy;
        private boolean returned;
        private boolean retired;

        private PooledConnection(Connection delegate) {
            this.delegate = delegate;
        }
    }
}
