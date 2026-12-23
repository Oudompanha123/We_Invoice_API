package com.spring.app.util;

import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.SecurityContext;
import com.spring.app.domain.permission.Permission;
import com.spring.app.domain.role.Role;
import com.spring.app.domain.user.User;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.core.io.Resource;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.NoSuchAlgorithmException;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.spec.InvalidKeySpecException;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

@Component
@Slf4j
public class JwtUtil {

    private static final String TOKEN_TYPE_ACCESS = "access";
    private static final String TOKEN_TYPE_REFRESH = "refresh";
    private static final String CLAIM_TOKEN_TYPE = "token_type";
    private static final String CLAIM_USER_ID = "userId";
    private static final String CLAIM_EMAIL = "email";
    private static final String CLAIM_FULL_NAME = "fullName";
    private static final String CLAIM_ROLES = "roles";
    private static final String CLAIM_PERMISSIONS = "permissions";
    private static final String RSA_ALGORITHM = "RSA";

    private final JwtEncoder jwtEncoder;
    private final JwtDecoder jwtDecoder;
    @Getter
    private final long accessTtlSeconds;
    private final int refreshTtlDays;
    private final String issuer;
    private final String audience;

    /**
     * Keys come from jwt.private-key-pem / jwt.public-key-pem (the PEM text itself, e.g. from an env
     * variable on a host such as Render) or else from jwt.private-key / jwt.public-key (a location such
     * as classpath:keys/private.pem or file:/opt/we-invoice/keys/private.pem).
     */
    public JwtUtil(@Value("${jwt.private-key:}") String privateKeyLocation,
                   @Value("${jwt.public-key:}") String publicKeyLocation,
                   @Value("${jwt.private-key-pem:}") String privateKeyPem,
                   @Value("${jwt.public-key-pem:}") String publicKeyPem,
                   @Value("${jwt.access-ttl-seconds}") long accessTtlSeconds,
                   @Value("${jwt.refresh-ttl-days}") int refreshTtlDays,
                   @Value("${jwt.issuer}") String issuer,
                   @Value("${jwt.audience}") String audience,
                   @Value("${jwt.key-id}")
                   String keyID
    ) {

        this.accessTtlSeconds = accessTtlSeconds;
        this.refreshTtlDays = refreshTtlDays;
        this.issuer = issuer;
        this.audience = audience;

        try {
            // Load RSA keys
            PrivateKey privateKey = loadPrivateKey(keyText(privateKeyPem, privateKeyLocation, "private"));
            PublicKey publicKey = loadPublicKey(keyText(publicKeyPem, publicKeyLocation, "public"));

            // Setup JWT encoder/decoder
            JWK jwk = new RSAKey.Builder((java.security.interfaces.RSAPublicKey) publicKey)
                    .privateKey((java.security.interfaces.RSAPrivateKey) privateKey)
                    .keyID(keyID) // Add key ID for better key management
                    .build();

            JWKSource<SecurityContext> jwkSource = new ImmutableJWKSet<>(new JWKSet(jwk));
            this.jwtEncoder = new NimbusJwtEncoder(jwkSource);
            this.jwtDecoder = NimbusJwtDecoder.withPublicKey((java.security.interfaces.RSAPublicKey) publicKey)
                    .build();

            log.info("JWT utility initialized successfully with issuer: {}", issuer);
        } catch (Exception e) {
            log.error("Failed to initialize JWT utility", e);
            throw new IllegalStateException("JWT configuration error", e);
        }
    }

    public String generateAccessToken(User user) {
        if (user == null) {
            throw new IllegalArgumentException("User cannot be null");
        }

        Map<String, Object> claims = buildUserClaims(user);
        return generateAccessToken(user.getUsername(), claims);
    }

    public String generateAccessToken(String username, Map<String, Object> claims) {
        if (!StringUtils.hasText(username)) {
            throw new IllegalArgumentException("Username cannot be null or empty");
        }

        Instant now = Instant.now();
        JwtClaimsSet claimsSet = JwtClaimsSet.builder()
                .issuer(issuer)
                .audience(Collections.singletonList(audience))
                .subject(claims.get(CLAIM_USER_ID).toString())
                .issuedAt(now)
                .expiresAt(now.plus(accessTtlSeconds, ChronoUnit.SECONDS))
                .notBefore(now) // Add not-before claim for security
                .id(UUID.randomUUID().toString()) // Add unique JWT ID
                .claim(CLAIM_TOKEN_TYPE, TOKEN_TYPE_ACCESS)
                .claims(claimsMap -> {
                    if (claims != null) {
                        claimsMap.putAll(claims);
                    }
                })
                .build();

        return jwtEncoder.encode(JwtEncoderParameters.from(claimsSet)).getTokenValue();
    }

    public String generateRefreshToken(String username) {
        if (!StringUtils.hasText(username)) {
            throw new IllegalArgumentException("Username cannot be null or empty");
        }

        Instant now = Instant.now();
        JwtClaimsSet claimsSet = JwtClaimsSet.builder()
                .issuer(issuer)
                .audience(Collections.singletonList(audience))
                .subject(username)
                .issuedAt(now)
                .expiresAt(now.plus(refreshTtlDays, ChronoUnit.DAYS))
                .notBefore(now)
                .id(UUID.randomUUID().toString())
                .claim(CLAIM_TOKEN_TYPE, TOKEN_TYPE_REFRESH)
                .build();

        return jwtEncoder.encode(JwtEncoderParameters.from(claimsSet)).getTokenValue();
    }

    /**
     * Access token for an ERP system calling the open API with its client credentials.
     * It carries the ERP_CLIENT role and the ERP system id, and no user.
     */
    public String generateErpAccessToken(Long erpSystemId, String clientId, long ttlSeconds) {
        Instant now = Instant.now();
        JwtClaimsSet claimsSet = JwtClaimsSet.builder()
                .issuer(issuer)
                .audience(Collections.singletonList(audience))
                .subject("erp:" + erpSystemId)
                .issuedAt(now)
                .expiresAt(now.plus(ttlSeconds, ChronoUnit.SECONDS))
                .notBefore(now)
                .id(UUID.randomUUID().toString())
                .claim(CLAIM_TOKEN_TYPE, "erp_access")
                .claim("erpSystemId", erpSystemId)
                .claim("username", clientId)
                .claim(CLAIM_ROLES, List.of("ERP_CLIENT"))
                .claim("scope", "ERP_CLIENT")
                .build();
        return jwtEncoder.encode(JwtEncoderParameters.from(claimsSet)).getTokenValue();
    }

    /**
     * Access token for a third-party client app (the /connect flow).
     * It carries the API_CLIENT role and the client's id, and no user.
     */
    public String generateClientAccessToken(Long apiClientId, String clientId, long ttlSeconds) {
        Instant now = Instant.now();
        JwtClaimsSet claimsSet = JwtClaimsSet.builder()
                .issuer(issuer)
                .audience(Collections.singletonList(audience))
                .subject("client:" + apiClientId)
                .issuedAt(now)
                .expiresAt(now.plus(ttlSeconds, ChronoUnit.SECONDS))
                .notBefore(now)
                .id(UUID.randomUUID().toString())
                .claim(CLAIM_TOKEN_TYPE, "client_access")
                .claim("apiClientId", apiClientId)
                .claim("username", clientId)
                .claim(CLAIM_ROLES, List.of("API_CLIENT"))
                .claim("scope", "API_CLIENT")
                .build();
        return jwtEncoder.encode(JwtEncoderParameters.from(claimsSet)).getTokenValue();
    }

    public Jwt decodeToken(String token) {
        if (!StringUtils.hasText(token)) {
            throw new BadCredentialsException("Token cannot be null or empty");
        }

        try {
            return jwtDecoder.decode(token);
        } catch (JwtException e) {
            log.warn("Failed to decode JWT token: {}", e.getMessage());
            throw new BadCredentialsException("Invalid token", e);
        }
    }

    public void validateTokenType(Jwt jwt, String expectedType) {
        if (jwt == null) {
            throw new BadCredentialsException("JWT cannot be null");
        }

        String tokenType = jwt.getClaimAsString(CLAIM_TOKEN_TYPE);
        if (!expectedType.equals(tokenType)) {
            log.warn("Token type mismatch. Expected: {}, Got: {}", expectedType, tokenType);
            throw new BadCredentialsException(
                    String.format("Invalid token type. Expected: %s, Got: %s", expectedType, tokenType)
            );
        }
    }

    public boolean isAccessToken(Jwt jwt) {
        return TOKEN_TYPE_ACCESS.equals(jwt.getClaimAsString(CLAIM_TOKEN_TYPE));
    }

    public boolean isRefreshToken(Jwt jwt) {
        return TOKEN_TYPE_REFRESH.equals(jwt.getClaimAsString(CLAIM_TOKEN_TYPE));
    }

    public String extractUsername(Jwt jwt) {
        return jwt != null ? jwt.getSubject() : null;
    }

    public String extractTokenId(Jwt jwt) {
        return jwt != null ? jwt.getId() : null;
    }

    private Map<String, Object> buildUserClaims(User user) {
        Map<String, Object> claims = new HashMap<>();

        // Add basic user info
        claims.put(CLAIM_USER_ID, user.getUserId());
        claims.put("username", user.getUsername());
        // Optional fields: company logins created with an ERP system have no email or full name
        if (user.getEmail() != null) claims.put(CLAIM_EMAIL, user.getEmail());
        if (user.getFullName() != null) claims.put(CLAIM_FULL_NAME, user.getFullName());

        // Add roles and permissions if present
        if (user.getRoles() != null && !user.getRoles().isEmpty()) {
            Set<String> roles = user.getRoles().stream()
                    .map(Role::getRoleName)
                    .collect(Collectors.toSet());
            claims.put(CLAIM_ROLES, roles);
            // The web UI reads "scope" to decide what to show: SYS_ADMIN gets full access
            claims.put("scope", roles.contains("SYS_ADMIN") ? "SYS_ADMIN" : "USER");

            Set<String> permissions = user.getRoles().stream()
                    .flatMap(role -> role.getPermissions().stream())
                    .map(Permission::getPermissionName)
                    .collect(Collectors.toSet());
            claims.put(CLAIM_PERMISSIONS, permissions);
        }

        return claims;
    }

    private PrivateKey loadPrivateKey(String keyContent) throws NoSuchAlgorithmException, InvalidKeySpecException {
        String cleanedKey = cleanPemKey(keyContent, "PRIVATE KEY");

        byte[] keyBytes = Base64.getDecoder().decode(cleanedKey);
        PKCS8EncodedKeySpec spec = new PKCS8EncodedKeySpec(keyBytes);
        return KeyFactory.getInstance(RSA_ALGORITHM).generatePrivate(spec);
    }

    private PublicKey loadPublicKey(String keyContent) throws NoSuchAlgorithmException, InvalidKeySpecException {
        String cleanedKey = cleanPemKey(keyContent, "PUBLIC KEY");

        byte[] keyBytes = Base64.getDecoder().decode(cleanedKey);
        X509EncodedKeySpec spec = new X509EncodedKeySpec(keyBytes);
        return KeyFactory.getInstance(RSA_ALGORITHM).generatePublic(spec);
    }

    /** The PEM text if given, else the content at the location. */
    private static String keyText(String pem, String location, String which) throws IOException {
        if (StringUtils.hasText(pem)) {
            return pem;
        }
        if (!StringUtils.hasText(location)) {
            throw new IOException("No JWT " + which + " key: set jwt." + which + "-key-pem (JWT_" + which.toUpperCase()
                    + "_KEY_PEM) or jwt." + which + "-key (JWT_" + which.toUpperCase() + "_KEY)");
        }
        Resource resource = new DefaultResourceLoader().getResource(location);
        if (!resource.exists()) {
            throw new IOException("Key resource does not exist or cannot be read: " + resource.getDescription());
        }
        return new String(resource.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    }

    private String cleanPemKey(String key, String keyType) {
        return key
                .replaceAll("-----BEGIN " + keyType + "-----", "")
                .replaceAll("-----END " + keyType + "-----", "")
                .replace("\\n", "")
                .replaceAll("\\s", "");
    }

    @Bean
    public JwtDecoder jwtDecoder() {
        return this.jwtDecoder;
    }

    @Bean
    public JwtEncoder jwtEncoder() {
        return this.jwtEncoder;
    }
}