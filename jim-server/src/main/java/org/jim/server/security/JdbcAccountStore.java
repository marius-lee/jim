package org.jim.server.security;

import org.jim.server.store.SqlMonitor;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/**
 * MySQL 账号存储实现。
 * 一期每次操作直接获取连接；三期可通过 DataSource 构造器接入连接池并纳入 SQL 监控。
 */
public class JdbcAccountStore implements AccountStore {

    private final String url;
    private final String user;
    private final String password;
    private final DataSource dataSource;

    static {
        try {
            Class.forName("com.mysql.jdbc.Driver");
        } catch (ClassNotFoundException ignored) {
            // JDBC 4 自动加载；驱动不在时由 getConnection 抛出异常。
        }
    }

    public JdbcAccountStore(String url, String user, String password) {
        this(url, user, password, null);
    }

    public JdbcAccountStore(DataSource dataSource) {
        this(null, null, null, dataSource);
    }

    private JdbcAccountStore(String url, String user, String password, DataSource dataSource) {
        this.url = url;
        this.user = user;
        this.password = password;
        this.dataSource = dataSource;
    }

    @Override
    public Account findByUsername(String username) throws SQLException {
        return queryOne("account.findByUsername",
                "SELECT user_id, username, password_hash, nick, avatar, sign, status "
                        + "FROM im_account WHERE username = ?", username);
    }

    @Override
    public Account findByUserId(String userId) throws SQLException {
        return queryOne("account.findByUserId",
                "SELECT user_id, username, password_hash, nick, avatar, sign, status "
                        + "FROM im_account WHERE user_id = ?", userId);
    }

    @Override
    public boolean create(final Account account) throws SQLException {
        if (account == null || account.getUserId() == null || account.getUsername() == null
                || account.getPasswordHash() == null) {
            return false;
        }
        return SqlMonitor.execute("account.create", new SqlMonitor.SqlAction<Boolean>() {
            @Override
            public Boolean execute() throws SQLException {
                String sql = "INSERT INTO im_account(user_id, username, password_hash, nick, avatar, sign, status, create_time, update_time) "
                        + "VALUES(?,?,?,?,?,?,?,?,?)";
                long now = System.currentTimeMillis();
                try (Connection conn = getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setString(1, account.getUserId());
                    ps.setString(2, account.getUsername());
                    ps.setString(3, account.getPasswordHash());
                    ps.setString(4, account.getNick());
                    ps.setString(5, account.getAvatar());
                    ps.setString(6, account.getSign());
                    ps.setString(7, account.getStatus() == null ? "offline" : account.getStatus());
                    ps.setLong(8, now);
                    ps.setLong(9, now);
                    return Boolean.valueOf(ps.executeUpdate() == 1);
                }
            }
        }).booleanValue();
    }

    private Account queryOne(String operation, final String sql, final String key) throws SQLException {
        if (key == null) {
            return null;
        }
        return SqlMonitor.execute(operation, new SqlMonitor.SqlAction<Account>() {
            @Override
            public Account execute() throws SQLException {
                try (Connection conn = getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setString(1, key);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            return null;
                        }
                        Account account = new Account();
                        account.setUserId(rs.getString("user_id"));
                        account.setUsername(rs.getString("username"));
                        account.setPasswordHash(rs.getString("password_hash"));
                        account.setNick(rs.getString("nick"));
                        account.setAvatar(rs.getString("avatar"));
                        account.setSign(rs.getString("sign"));
                        account.setStatus(rs.getString("status"));
                        return account;
                    }
                }
            }
        });
    }

    private Connection getConnection() throws SQLException {
        if (dataSource != null) {
            return dataSource.getConnection();
        }
        if (url == null || url.length() == 0) {
            throw new SQLException("jim.jdbc.url is not configured");
        }
        return DriverManager.getConnection(url, user, password);
    }
}
