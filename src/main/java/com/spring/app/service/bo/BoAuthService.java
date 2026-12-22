package com.spring.app.service.bo;

import com.spring.app.exception.BusinessException;
import com.spring.app.payload.auth.AuthResponse;
import com.spring.app.payload.auth.LoginRequest;
import com.spring.app.payload.bo.BoLoginRequest;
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

    public AuthResponse login(BoLoginRequest request) {
        LoginRequest login = new LoginRequest();
        login.setUsername(request.userId());
        login.setPassword(request.password());
        try {
            return authService.login(login);
        } catch (BadCredentialsException e) {
            // 400, not 401: the web UI treats any 401 as "session expired" and signs the user out,
            // which would hide this message on the login page.
            throw new BusinessException(e.getMessage(), "AUTHENTICATION_FAILED", HttpStatus.BAD_REQUEST);
        }
    }
}
