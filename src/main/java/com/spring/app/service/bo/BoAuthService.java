package com.spring.app.service.bo;

import com.spring.app.exception.BusinessException;
import com.spring.app.payload.auth.AuthResponse;
import com.spring.app.payload.auth.LoginRequest;
import com.spring.app.payload.bo.BoLoginRequest;
import com.spring.app.payload.bo.BoRefreshRequest;
import com.spring.app.security.ratelimit.LoginAttemptLimiter;
import com.spring.app.service.auth.AuthService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Service;

/** Login for the web UI. */
@Service
@RequiredArgsConstructor
public class BoAuthService {

    private final AuthService authService;
    private final LoginAttemptLimiter limiter;

    public AuthResponse login(BoLoginRequest request) {
        LoginRequest login = new LoginRequest();
        login.setUsername(request.userId());
        login.setPassword(request.password());
        limiter.check(LoginAttemptLimiter.Scope.USER, request.userId());
        try {
            AuthResponse response = authService.login(login);
            limiter.succeeded(LoginAttemptLimiter.Scope.USER, request.userId());
            return response;
        } catch (BadCredentialsException e) {
            limiter.failed(LoginAttemptLimiter.Scope.USER, request.userId());
            // 400, not 401: the web UI treats any 401 as "session expired" and signs the user out,
            // which would hide this message on the login page.
            throw new BusinessException(e.getMessage(), "AUTHENTICATION_FAILED", HttpStatus.BAD_REQUEST);
        }
    }

    /**
     * New access token from a refresh token. 401 when the refresh token is invalid,
     * expired or its user is no longer active: the web UI then signs the user out.
     */
    public AuthResponse refresh(BoRefreshRequest request) {
        try {
            return authService.refreshToken(request.refreshToken());
        } catch (BadCredentialsException e) {
            throw BusinessException.unauthorized("Session expired. Please sign in again.");
        }
    }
}
