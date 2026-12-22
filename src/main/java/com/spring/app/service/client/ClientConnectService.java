package com.spring.app.service.client;

import com.spring.app.domain.client.*;
import com.spring.app.domain.erp.ErpSystemRepository;
import com.spring.app.domain.user.User;
import com.spring.app.enums.RoleName;
import com.spring.app.enums.Status;
import com.spring.app.exception.BusinessException;
import com.spring.app.payload.client.ConnectResponse;
import com.spring.app.payload.client.RevokeResponse;
import com.spring.app.payload.openapi.ErpTokenRequest;
import com.spring.app.payload.openapi.ErpTokenResponse;
import com.spring.app.security.SecurityUser;
import com.spring.app.security.ratelimit.LoginAttemptLimiter;
import com.spring.app.util.JwtUtil;
import com.spring.app.util.SecretGenerator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.UriComponentsBuilder;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.UUID;

/**
 * The /connect flow for third-party client apps:
 * client token, company sign-in (authorization code), connect, revoke.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ClientConnectService {

    private static final long CODE_TTL_SECONDS = 300;

    private final ApiClientRepository apiClientRepository;
    private final ClientConnectionRepository connectionRepository;
    private final AuthorizationCodeRepository codeRepository;
    private final ErpSystemRepository erpSystemRepository;
    private final AuthenticationManager authenticationManager;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;
    private final LoginAttemptLimiter limiter;

    @Value("${app.open-api.access-ttl-seconds:3600}")
    private long accessTtlSeconds;

    @Transactional(readOnly = true)
    public ErpTokenResponse issueToken(ErpTokenRequest request) {
        limiter.check(LoginAttemptLimiter.Scope.API_CLIENT, request.clientId());
        ApiClient client = apiClientRepository.findByClientIdAndStatus(request.clientId().trim(), Status.ACTIVE).orElse(null);
        if (client == null || !passwordEncoder.matches(request.clientSecret(), client.getClientSecretHash())) {
            log.warn("Client token request rejected for client_id {}", request.clientId());
            limiter.failed(LoginAttemptLimiter.Scope.API_CLIENT, request.clientId());
            throw BusinessException.unauthorized("Invalid client_id or client_secret");
        }
        limiter.succeeded(LoginAttemptLimiter.Scope.API_CLIENT, request.clientId());
        String token = jwtUtil.generateClientAccessToken(client.getId(), client.getClientId(), accessTtlSeconds);
        return new ErpTokenResponse(token, "Bearer", accessTtlSeconds);
    }

    /** The client and redirect of an authorize request, or 400 when either is not registered. */
    @Transactional(readOnly = true)
    public ApiClient checkAuthorizeRequest(String clientId, String redirectUrl) {
        ApiClient client = clientId == null ? null
                : apiClientRepository.findByClientIdAndStatus(clientId, Status.ACTIVE).orElse(null);
        if (client == null) {
            throw new BusinessException("Unknown application", "INVALID_CLIENT");
        }
        // Exact match only: a code must never be sent anywhere else
        if (!client.allowsRedirect(redirectUrl)) {
            throw new BusinessException("This application is not allowed to redirect to " + redirectUrl, "INVALID_REDIRECT");
        }
        return client;
    }

    /**
     * Signs the company in and returns the redirect URL carrying a new authorization code.
     * Only company logins can connect: they own the invoices.
     */
    @Transactional
    public String authorize(String clientId, String redirectUrl, String userId, String password) {
        ApiClient client = checkAuthorizeRequest(clientId, redirectUrl);

        // Same accounts as the web login, so the same counters
        limiter.check(LoginAttemptLimiter.Scope.USER, userId);
        User user;
        try {
            var auth = authenticationManager.authenticate(new UsernamePasswordAuthenticationToken(userId, password));
            user = ((SecurityUser) auth.getPrincipal()).user();
            limiter.succeeded(LoginAttemptLimiter.Scope.USER, userId);
        } catch (AuthenticationException e) {
            limiter.failed(LoginAttemptLimiter.Scope.USER, userId);
            throw new BusinessException("Invalid user ID or password", "AUTHENTICATION_FAILED");
        }
        boolean companyLogin = user.getRoles().stream().anyMatch(r -> RoleName.USER.equals(r.getRoleName()))
                && user.getRoles().stream().noneMatch(r -> RoleName.SYS_ADMIN.equals(r.getRoleName()));
        if (!companyLogin) {
            throw new BusinessException("Only company accounts can be connected", "NOT_A_COMPANY_ACCOUNT");
        }

        String code = SecretGenerator.token(32);
        codeRepository.save(AuthorizationCode.builder()
                .codeHash(sha256(code))
                .apiClient(client)
                .user(user)
                .redirectUrl(redirectUrl)
                .expiresAt(Instant.now().plusSeconds(CODE_TTL_SECONDS))
                .build());
        log.info("Authorization code issued to client {} for user {}", client.getClientId(), user.getUserId());

        return UriComponentsBuilder.fromUriString(redirectUrl).queryParam("code", code).build().toUriString();
    }

    /** Exchanges a code from the sign-in popup for a connection (member_id). */
    @Transactional
    public ConnectResponse connect(Jwt clientToken, String code) {
        ApiClient client = currentClient(clientToken);
        AuthorizationCode authCode = codeRepository.findByCodeHash(sha256(code))
                .filter(c -> c.getApiClient().getId().equals(client.getId()))
                .orElseThrow(() -> new BusinessException("Invalid authorization code", "INVALID_CODE"));
        if (authCode.getUsedAt() != null) {
            throw new BusinessException("Authorization code already used", "INVALID_CODE");
        }
        if (authCode.getExpiresAt().isBefore(Instant.now())) {
            throw new BusinessException("Authorization code expired", "INVALID_CODE");
        }
        authCode.setUsedAt(Instant.now());

        User user = authCode.getUser();
        Instant now = Instant.now();
        ClientConnection connection = connectionRepository
                .findByApiClientIdAndUserUserId(client.getId(), user.getUserId())
                .orElseGet(() -> ClientConnection.builder()
                        .apiClient(client)
                        .user(user)
                        .memberId("mbr_" + UUID.randomUUID().toString().replace("-", ""))
                        .build());
        connection.setStatus(Status.ACTIVE);
        connection.setConnectedAt(now);
        connection.setRevokedAt(null);
        connectionRepository.save(connection);

        log.info("Client {} connected to user {} as {}", client.getClientId(), user.getUserId(), connection.getMemberId());
        return toResponse(connection);
    }

    @Transactional
    public RevokeResponse revoke(Jwt clientToken, String memberId) {
        ApiClient client = currentClient(clientToken);
        ClientConnection connection = connectionRepository.findByMemberIdAndApiClientId(memberId, client.getId())
                .orElseThrow(() -> BusinessException.notFound("Member", memberId));
        if (connection.getStatus() == Status.ACTIVE) {
            connection.setStatus(Status.INACTIVE);
            connection.setRevokedAt(Instant.now());
            log.info("Client {} disconnected member {}", client.getClientId(), memberId);
        }
        return new RevokeResponse(memberId, "REVOKED");
    }

    /** The active connection a client refers to with X-Member-Id. */
    @Transactional(readOnly = true)
    public ClientConnection activeConnection(Jwt clientToken, String memberId) {
        if (memberId == null || memberId.isBlank()) {
            throw new BusinessException("X-Member-Id header is required", "MISSING_HEADER");
        }
        ApiClient client = currentClient(clientToken);
        ClientConnection connection = connectionRepository.findByMemberIdAndApiClientId(memberId.trim(), client.getId())
                .orElseThrow(() -> BusinessException.notFound("Member", memberId));
        if (connection.getStatus() != Status.ACTIVE) {
            throw new BusinessException("This member has disconnected", "MEMBER_DISCONNECTED", HttpStatus.FORBIDDEN);
        }
        if (connection.getUser().getStatus() != Status.ACTIVE) {
            throw new BusinessException("This member's account is not active", "MEMBER_INACTIVE", HttpStatus.FORBIDDEN);
        }
        return connection;
    }

    private ApiClient currentClient(Jwt token) {
        Object id = token.getClaim("apiClientId");
        if (id == null) {
            throw BusinessException.forbidden("Not a client app token");
        }
        return apiClientRepository.findById(Long.valueOf(id.toString()))
                .filter(c -> c.getStatus() == Status.ACTIVE)
                .orElseThrow(() -> BusinessException.unauthorized("Client app is no longer active"));
    }

    private ConnectResponse toResponse(ClientConnection connection) {
        User user = connection.getUser();
        var erpSystems = erpSystemRepository.findAllActiveByOwner(user.getUserId()).stream()
                .map(e -> new ConnectResponse.ErpSystemInfo(e.getSystemName(), e.getCompanyName(), e.getVatTin()))
                .toList();
        return new ConnectResponse(
                new ConnectResponse.BusinessInfo(connection.getMemberId(), user.getCompanyName(), user.getEmail(), erpSystems),
                "CONNECTED",
                connection.getConnectedAt().truncatedTo(ChronoUnit.SECONDS));
    }

    private static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
