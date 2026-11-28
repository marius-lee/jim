package org.jim.server.security;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.UUID;

/**
 * 轻量 HMAC-SHA256 JWT 实现（无第三方依赖）。
 *
 * Token 格式：base64url(header).base64url(payload).base64url(signature)
 * 校验内容：签名、过期时间 exp、签发者 iss、主题 sub。
 */
public class JwtTokenProvider {

    private static final String ALGORITHM = "HmacSHA256";
    private static final String TYPE = "JWT";
    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder DECODER = Base64.getUrlDecoder();

    private final byte[] secret;
    private final String issuer;
    private final long ttlSeconds;

    public JwtTokenProvider(String secret, String issuer, long ttlSeconds) {
        if (secret == null || secret.length() == 0) {
            throw new IllegalArgumentException("JWT secret must not be empty");
        }
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
        this.issuer = issuer;
        this.ttlSeconds = ttlSeconds > 0 ? ttlSeconds : 7200L;
    }

    /** 签发 token；userId 为空返回 null。 */
    public String createToken(String userId) {
        if (userId == null || userId.length() == 0) {
            return null;
        }
        long now = System.currentTimeMillis() / 1000L;
        JSONObject header = new JSONObject();
        header.put("alg", ALGORITHM);
        header.put("typ", TYPE);

        JSONObject payload = new JSONObject();
        payload.put("sub", userId);
        payload.put("iss", issuer);
        payload.put("iat", now);
        payload.put("exp", now + ttlSeconds);
        payload.put("jti", UUID.randomUUID().toString().replace("-", ""));

        String signingInput = encode(header.toJSONString().getBytes(StandardCharsets.UTF_8))
                + "." + encode(payload.toJSONString().getBytes(StandardCharsets.UTF_8));
        return signingInput + "." + encode(sign(signingInput));
    }

    /** 校验 token 并返回 userId；任何异常或无效均返回 null。 */
    public String verify(String token) {
        if (token == null || token.length() == 0) {
            return null;
        }
        try {
            String[] parts = token.split("\\.");
            if (parts.length != 3) {
                return null;
            }
            String signingInput = parts[0] + "." + parts[1];
            byte[] expected = sign(signingInput);
            byte[] actual = DECODER.decode(parts[2]);
            if (!MessageDigest.isEqual(expected, actual)) {
                return null;
            }
            JSONObject payload = JSON.parseObject(new String(DECODER.decode(parts[1]), StandardCharsets.UTF_8));
            long exp = payload.getLongValue("exp");
            if (exp <= System.currentTimeMillis() / 1000L) {
                return null;
            }
            if (issuer != null && !issuer.equals(payload.getString("iss"))) {
                return null;
            }
            String sub = payload.getString("sub");
            return (sub == null || sub.length() == 0) ? null : sub;
        } catch (Exception e) {
            return null;
        }
    }

    private byte[] sign(String signingInput) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(secret, ALGORITHM));
            return mac.doFinal(signingInput.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalStateException("JWT sign failed", e);
        }
    }

    private static String encode(byte[] bytes) {
        return ENCODER.encodeToString(bytes);
    }
}
