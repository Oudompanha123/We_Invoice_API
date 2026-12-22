package com.spring.app.service.auth;

import com.spring.app.domain.user.User;
import com.spring.app.domain.user.UserRepository;
import com.spring.app.payload.auth.AuthResponse;
import com.spring.app.payload.auth.LoginRequest;
import com.spring.app.security.SecurityUser;
import com.spring.app.util.JwtUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.*;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;


@Service
@RequiredArgsConstructor
@Slf4j
public class AuthServiceImpl implements AuthService {

    private static final String TOKEN_TYPE_REFRESH = "refresh";

    private final AuthenticationManager authenticationManager;
    private final UserRepository userRepository;
    private final JwtUtil jwtUtil;


    @Override
    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        validateLoginRequest(request);

        log.info("Login attempt for user: {}", request.getUsername());

        User user = authenticateUser(request);
        TokenPair tokens = generateTokens(user);

        log.info("User logged in successfully: {}", user.getUsername());
        return buildAuthResponse(user, tokens);
    }

    @Override
    @Transactional(readOnly = true)
    public AuthResponse refreshToken(String refreshToken) {
        if (!StringUtils.hasText(refreshToken)) {
            throw new BadCredentialsException("Refresh token cannot be null or empty");
        }

        log.info("Processing refresh token request");

        try {
            Jwt jwt = jwtUtil.decodeToken(refreshToken);
            jwtUtil.validateTokenType(jwt, TOKEN_TYPE_REFRESH);

            String username = jwt.getClaims().get("sub").toString();
            if (!StringUtils.hasText(username)) {
                throw new BadCredentialsException("Invalid token: missing subject");
            }

            User user = loadUserWithDetails(username);
            String newAccessToken = jwtUtil.generateAccessToken(user);
            TokenPair tokens = new TokenPair(newAccessToken, refreshToken);

            log.info("Token refreshed successfully for user: {}", username);
            return buildAuthResponse(user, tokens);

        } catch (JwtException e) {
            log.warn("Invalid refresh token: {}", e.getMessage());
            throw new BadCredentialsException("Invalid refresh token", e);
        }
    }



    private void validateLoginRequest(LoginRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Login request cannot be null");
        }

        if (!StringUtils.hasText(request.getUsername())) {
            throw new IllegalArgumentException("Username cannot be null or empty");
        }

        if (!StringUtils.hasText(request.getPassword())) {
            throw new IllegalArgumentException("Password cannot be null or empty");
        }
    }



    private User authenticateUser(LoginRequest request) {
        try {
            UsernamePasswordAuthenticationToken authToken =
                    new UsernamePasswordAuthenticationToken(request.getUsername(), request.getPassword());

            Authentication authentication = authenticationManager.authenticate(authToken);
            SecurityUser principal = (SecurityUser) authentication.getPrincipal();

            return principal.user();

        } catch (BadCredentialsException e) {
            log.warn("Invalid credentials for user: {}", request.getUsername());
            throw new BadCredentialsException("Invalid username or password");
        } catch (DisabledException e) {
            log.warn("Account disabled for user: {}", request.getUsername());
            throw new BadCredentialsException("Account is disabled");
        } catch (LockedException e) {
            log.warn("Account locked for user: {}", request.getUsername());
            throw new BadCredentialsException("Account is locked");
        } catch (AccountExpiredException e) {
            log.warn("Account expired for user: {}", request.getUsername());
            throw new BadCredentialsException("Account is expired");
        } catch (CredentialsExpiredException e) {
            log.warn("Credentials expired for user: {}", request.getUsername());
            throw new BadCredentialsException("Credentials are expired");
        } catch (Exception e) {
            log.error("Authentication error for user: {}", request.getUsername(), e);
            throw new BadCredentialsException("Authentication failed");
        }
    }

    private TokenPair generateTokens(User user) {
        String accessToken = jwtUtil.generateAccessToken(user);
        String refreshToken = jwtUtil.generateRefreshToken(user.getUserId().toString());
        return new TokenPair(accessToken, refreshToken);
    }

    private User loadUserWithDetails(String username) {
        return userRepository.findByUsernameWithRolesAndPermissionsByUserId(Long.valueOf(username))
                .orElseThrow(() -> {
                    log.error("User not found during token refresh: {}", username);
                    return new BadCredentialsException("User not found");
                });
    }

    private AuthResponse buildAuthResponse(User user, TokenPair tokens) {
        AuthResponse.UserInfo userInfo = new AuthResponse.UserInfo(
                user.getUserId(),
                user.getUsername(),
                user.getEmail(),
                user.getFullName()
        );

        return new AuthResponse(
                tokens.accessToken(),
                tokens.refreshToken(),
                jwtUtil.getAccessTtlSeconds(),
                "Bearer",
                userInfo
        );
    }


    // Helper record for a token pair
    private record TokenPair(String accessToken, String refreshToken) {}
}