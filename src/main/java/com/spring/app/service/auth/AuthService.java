package com.spring.app.service.auth;


import com.spring.app.payload.auth.AuthResponse;
import com.spring.app.payload.auth.LoginRequest;

public interface AuthService {
    AuthResponse login(LoginRequest request);
    AuthResponse refreshToken(String refreshToken);
}
