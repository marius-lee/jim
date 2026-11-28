package org.jim.server.config;

import org.jim.server.security.AccountStore;
import org.jim.server.security.JwtTokenProvider;

/**
 * 安全配置：鉴权模式、JWT 参数与账号存储 SPI。
 *
 * 默认 mode=simple，保持原 demo 行为；设置为 jwt 时由 JimServer 自动替换
 * LoginReqHandler 的 processor 并让 AuthReqHandler 真实校验 token。
 */
public class SecurityConfig {

    /** 旧行为：鉴权接口仅回显 token，登录不校验密码。 */
    public static final String MODE_SIMPLE = "simple";
    /** 工业化行为：JWT + 账号密码校验。 */
    public static final String MODE_JWT = "jwt";

    private String mode = MODE_SIMPLE;
    private String jwtSecret = "jim-dev-secret-change-me-in-production-0001";
    private String jwtIssuer = "jim";
    private long jwtTtlSeconds = 7200L;
    private int passwordIterations = 120000;

    private AccountStore accountStore;
    private transient JwtTokenProvider tokenProvider;

    public boolean isJwtEnabled() {
        return MODE_JWT.equalsIgnoreCase(mode);
    }

    public JwtTokenProvider tokenProvider() {
        if (tokenProvider == null) {
            synchronized (this) {
                if (tokenProvider == null) {
                    tokenProvider = new JwtTokenProvider(jwtSecret, jwtIssuer, jwtTtlSeconds);
                }
            }
        }
        return tokenProvider;
    }

    public String getMode() {
        return mode;
    }

    public void setMode(String mode) {
        this.mode = mode;
    }

    public String getJwtSecret() {
        return jwtSecret;
    }

    public void setJwtSecret(String jwtSecret) {
        this.jwtSecret = jwtSecret;
        this.tokenProvider = null;
    }

    public String getJwtIssuer() {
        return jwtIssuer;
    }

    public void setJwtIssuer(String jwtIssuer) {
        this.jwtIssuer = jwtIssuer;
        this.tokenProvider = null;
    }

    public long getJwtTtlSeconds() {
        return jwtTtlSeconds;
    }

    public void setJwtTtlSeconds(long jwtTtlSeconds) {
        this.jwtTtlSeconds = jwtTtlSeconds;
        this.tokenProvider = null;
    }

    public int getPasswordIterations() {
        return passwordIterations;
    }

    public void setPasswordIterations(int passwordIterations) {
        this.passwordIterations = passwordIterations;
    }

    public AccountStore getAccountStore() {
        return accountStore;
    }

    public void setAccountStore(AccountStore accountStore) {
        this.accountStore = accountStore;
    }

    public JwtTokenProvider getTokenProvider() {
        return tokenProvider;
    }

    public void setTokenProvider(JwtTokenProvider tokenProvider) {
        this.tokenProvider = tokenProvider;
    }
}
