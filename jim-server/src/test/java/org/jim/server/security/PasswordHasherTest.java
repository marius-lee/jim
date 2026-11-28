package org.jim.server.security;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class PasswordHasherTest {

    @Test
    public void hashAndVerify() {
        String encoded = PasswordHasher.hash("123456", 1000);
        assertTrue(encoded.startsWith("pbkdf2$1000$"));
        assertEquals(4, encoded.split("\\$").length);
        assertTrue(PasswordHasher.verify("123456", encoded));
    }

    @Test
    public void wrongPasswordOrTamperedHashIsRejected() {
        String encoded = PasswordHasher.hash("correct-password", 1000);
        assertFalse(PasswordHasher.verify("wrong-password", encoded));
        assertFalse(PasswordHasher.verify(null, encoded));

        String tampered = encoded.substring(0, encoded.length() - 2) + "aa";
        assertFalse(PasswordHasher.verify("correct-password", tampered));
        assertFalse(PasswordHasher.verify("correct-password", "not-a-hash"));
    }

    @Test
    public void twoHashesOfSamePasswordDiffer() {
        assertFalse(PasswordHasher.hash("same", 1000).equals(PasswordHasher.hash("same", 1000)));
    }
}
