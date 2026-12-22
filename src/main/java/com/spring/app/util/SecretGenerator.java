package com.spring.app.util;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/** Random identifiers and secrets for ERP credentials. */
public final class SecretGenerator {

    private static final SecureRandom RANDOM = new SecureRandom();

    private SecretGenerator() {
    }

    /** URL-safe random string with the given number of random bytes. */
    public static String token(int bytes) {
        byte[] buf = new byte[bytes];
        RANDOM.nextBytes(buf);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(buf);
    }

    public static String hex(int bytes) {
        byte[] buf = new byte[bytes];
        RANDOM.nextBytes(buf);
        return HexFormat.of().formatHex(buf);
    }

    /** Keeps the last 4 characters: "************a1B2". */
    public static String mask(String secret) {
        if (secret == null || secret.length() <= 4) return "****";
        return "*".repeat(12) + secret.substring(secret.length() - 4);
    }
}
