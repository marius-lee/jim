package org.jim.server.processor.login;

import org.jim.core.ImChannelContext;
import org.jim.core.packets.LoginReqBody;
import org.jim.core.packets.LoginRespBody;
import org.jim.core.packets.User;
import org.jim.core.packets.UserStatusType;
import org.jim.server.protocol.AbstractProtocolCmdProcessor;
import org.jim.server.security.Account;
import org.jim.server.security.AccountStore;
import org.jim.server.security.JwtTokenProvider;
import org.jim.server.security.PasswordHasher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 工业化登录处理器：支持密码登录与 JWT token 登录。
 *
 * 仅当 jim.security.mode=jwt 时由 JimServer 自动注入；
 * 业务也可通过 CommandManager 手动注册。
 */
public class JwtLoginProcessor extends AbstractProtocolCmdProcessor implements LoginCmdProcessor {

    private static final Logger log = LoggerFactory.getLogger(JwtLoginProcessor.class);

    private final AccountStore accountStore;
    private final JwtTokenProvider tokenProvider;

    public JwtLoginProcessor(AccountStore accountStore, JwtTokenProvider tokenProvider) {
        this.accountStore = accountStore;
        this.tokenProvider = tokenProvider;
    }

    @Override
    public LoginRespBody doLogin(LoginReqBody loginReqBody, ImChannelContext imChannelContext) {
        if (loginReqBody == null || accountStore == null || tokenProvider == null) {
            return LoginRespBody.failed("login is not configured");
        }
        try {
            Account account = null;
            String usedToken = loginReqBody.getToken();

            if (usedToken != null && usedToken.trim().length() > 0) {
                String userId = tokenProvider.verify(usedToken);
                if (userId != null) {
                    account = accountStore.findByUserId(userId);
                }
            } else {
                String username = loginReqBody.getUserId();
                String password = loginReqBody.getPassword();
                if (username == null || username.trim().length() == 0
                        || password == null || password.length() == 0) {
                    return LoginRespBody.failed("invalid userId or password");
                }
                account = accountStore.findByUsername(username);
                if (account == null || !PasswordHasher.verify(password, account.getPasswordHash())) {
                    return LoginRespBody.failed("invalid userId or password");
                }
                usedToken = tokenProvider.createToken(account.getUserId());
            }

            if (account == null) {
                return LoginRespBody.failed("invalid token");
            }

            LoginRespBody success = LoginRespBody.success();
            success.setToken(usedToken);
            success.setUser(toUser(account));
            return success;
        } catch (Exception e) {
            log.error("login error", e);
            return LoginRespBody.failed("login error");
        }
    }

    @Override
    public User getUser(LoginReqBody loginReqBody, ImChannelContext imChannelContext) {
        if (loginReqBody == null || accountStore == null || tokenProvider == null) {
            return null;
        }
        String token = loginReqBody.getToken();
        if (token == null || token.length() == 0) {
            return null;
        }
        try {
            String userId = tokenProvider.verify(token);
            if (userId == null) {
                return null;
            }
            Account account = accountStore.findByUserId(userId);
            return account == null ? null : toUser(account);
        } catch (Exception e) {
            log.error("load user by token error", e);
            return null;
        }
    }

    @Override
    public void onSuccess(User user, ImChannelContext imChannelContext) {
        if (log.isInfoEnabled()) {
            log.info("login success, userId={}", user == null ? null : user.getUserId());
        }
    }

    @Override
    public void onFailed(ImChannelContext imChannelContext) {
        if (log.isInfoEnabled()) {
            log.info("login failed");
        }
    }

    private User toUser(Account account) {
        return User.newBuilder()
                .userId(account.getUserId())
                .nick(account.getNick())
                .avatar(account.getAvatar())
                .sign(account.getSign())
                .status(UserStatusType.ONLINE.getStatus())
                .build();
    }
}
