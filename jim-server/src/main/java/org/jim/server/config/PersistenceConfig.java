package org.jim.server.config;

import org.jim.server.store.ReliableMessageStore;

/**
 * 可信持久化配置。默认关闭，开启后使用 MySQL 作为消息可信源，
 * Redis 仍负责在线状态与缓存。
 */
public class PersistenceConfig {

    private boolean jdbcEnabled = false;
    private String jdbcUrl;
    private String jdbcUser;
    private String jdbcPassword;
    private ReliableMessageStore messageStore;

    public boolean isJdbcEnabled() {
        return jdbcEnabled;
    }

    public void setJdbcEnabled(boolean jdbcEnabled) {
        this.jdbcEnabled = jdbcEnabled;
    }

    public String getJdbcUrl() {
        return jdbcUrl;
    }

    public void setJdbcUrl(String jdbcUrl) {
        this.jdbcUrl = jdbcUrl;
    }

    public String getJdbcUser() {
        return jdbcUser;
    }

    public void setJdbcUser(String jdbcUser) {
        this.jdbcUser = jdbcUser;
    }

    public String getJdbcPassword() {
        return jdbcPassword;
    }

    public void setJdbcPassword(String jdbcPassword) {
        this.jdbcPassword = jdbcPassword;
    }

    public ReliableMessageStore getMessageStore() {
        return messageStore;
    }

    public void setMessageStore(ReliableMessageStore messageStore) {
        this.messageStore = messageStore;
    }
}
