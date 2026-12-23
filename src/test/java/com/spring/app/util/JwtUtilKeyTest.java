package com.spring.app.util;

import org.junit.jupiter.api.Test;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Base64;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtUtilKeyTest {

    private static String pem(String type, byte[] der) {
        return "-----BEGIN " + type + "-----\n"
                + Base64.getMimeEncoder(64, "\n".getBytes()).encodeToString(der)
                + "\n-----END " + type + "-----\n";
    }

    private static JwtUtil util(String privateLocation, String publicLocation, String privatePem, String publicPem) {
        return new JwtUtil(privateLocation, publicLocation, privatePem, publicPem, 60, 1, "main-api", "clients", "k1");
    }

    @Test
    void keysCanBeGivenAsPemTextAlsoOnOneLineWithEscapedNewlines() throws Exception {
        KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
        gen.initialize(2048);
        KeyPair pair = gen.generateKeyPair();
        String privatePem = pem("PRIVATE KEY", pair.getPrivate().getEncoded());
        String publicPem = pem("PUBLIC KEY", pair.getPublic().getEncoded());

        for (JwtUtil jwt : new JwtUtil[]{
                util("", "", privatePem, publicPem),
                // as pasted into a one-line env variable
                util("", "", privatePem.replace("\n", "\\n"), publicPem.replace("\n", "\\n"))}) {
            String token = jwt.generateAccessToken("user-1", Map.of("userId", "user-1"));
            assertThat(jwt.jwtDecoder().decode(token).getSubject()).isEqualTo("user-1");
        }
    }

    @Test
    void missingKeysSayWhichSettingToUse() {
        assertThatThrownBy(() -> util("", "", "", ""))
                .hasRootCauseMessage("No JWT private key: set jwt.private-key-pem (JWT_PRIVATE_KEY_PEM)"
                        + " or jwt.private-key (JWT_PRIVATE_KEY)");
        assertThatThrownBy(() -> util("file:/nonexistent/private.pem", "", "", ""))
                .rootCause().hasMessageContaining("does not exist or cannot be read");
    }
}
