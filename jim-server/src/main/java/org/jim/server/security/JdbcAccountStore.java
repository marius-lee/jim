package org.jim.server.security;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/**
 * MySQL 账号存储实现。
 * 一期每次操作直接获取连接；二期应替换为连接池（父 POM 已管理 Druid 版本）。
 */
public class JdbcAccountStore implements AccountStore {

    private final String url;
    private final String user;
    private final String password;

    static {
        try {
            Class.forName("com.mysql.jdbc.Driver");
        } catch (ClassNotFoundException ignored) {
            // JDBC 4 自动加载；驱动不在时由 getConnection 抛出异常。
        }
    }

    public JdbcAccountStore(String url, String user, String password) {
        this.url = url;
        this.user = user;
        this.password = password;
    }

    @Override
    public Account findByUsername(String username) throws SQLException {
        return queryOne("SELECT user_id, username, password_hash, nick, avatar, sign, status "
                + "FROM im_account WHERE username = ?", username);
    }

    @Override
    public Account findByUserId(String userId) throws SQLException {
        return queryOne("SELECT user_id, username, password_hash, nick, avatar, sign, status "
                + "FROM im_account WHERE user_id = ?", userId);
    }

    @Override
    public boolean create(Account account) throws SQLException {
        if (account == null || account.getUserId() == null || account.getUsername() == null
                || account.getPasswordHash() == null) {
            return false;
        }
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
            return ps.executeUpdate() == 1;
        }
    }

    private Account queryOne(String sql, String key) throws SQLException {
        if (key == null) {
            return null;
        }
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

    private Connection getConnection() throws SQLException {
        if (url == null || url.length() == 0) {
            throw new SQLException("jim.jdbc.url is not configured");
        }
        return DriverManager.getConnection(url, user, password);
    }
}
