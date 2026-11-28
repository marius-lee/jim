package org.jim.server.security;

import java.sql.SQLException;

/** 账号存储 SPI；业务可替换为 LDAP / OAuth2 / 内部账号系统。 */
public interface AccountStore {

    Account findByUsername(String username) throws SQLException;

    Account findByUserId(String userId) throws SQLException;

    /** 创建账号；passwordHash 由 PasswordHasher.hash 生成。 */
    boolean create(Account account) throws SQLException;
}
