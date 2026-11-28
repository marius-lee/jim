package org.jim.server.security;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class JwtTokenProviderTest {

    @Test
    public void createAndVerifyToken() {
        JwtTokenProvider provider = new JwtTokenProvider("test-secret-at-least-32-bytes-long-0001", "jim", 3600L);
        String token = provider.createToken("u001");
        assertEquals("u001", provider.verify(token));
    }

    @Test
    public void tamperedTokenIsRejected() {
        JwtTokenProvider provider = new JwtTokenProvider("test-secret-at-least-32-bytes-long-0001", "jim", 3600L);
        String token = provider.createToken("u001");
        String tampered = token.substring(0, token.length() - 1)
                + (token.endsWith("a") ? "b" : "a");
        assertNull(provider.verify(tampered));
        assertNull(provider.verify("not.a.token"));
        assertNull(provider.verify(null));
    }

    @Test
    public void issuerMismatchIsRejected() {
        JwtTokenProvider issuer = new JwtTokenProvider("test-secret-at-least-32-bytes-long-0001", "jim", 3600L);
        JwtTokenProvider other = new JwtTokenProvider("test-secret-at-least-32-bytes-long-0001", "other", 3600L);
        assertNull(other.verify(issuer.createToken("u001")));
    }
}
