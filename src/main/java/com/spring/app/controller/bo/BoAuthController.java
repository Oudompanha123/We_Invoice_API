package com.spring.app.controller.bo;

import com.spring.app.common.AbstractRestController;
import com.spring.app.common.ApiResponse;
import com.spring.app.payload.auth.AuthResponse;
import com.spring.app.payload.bo.BoLoginRequest;
import com.spring.app.payload.bo.BoRefreshRequest;
import com.spring.app.service.bo.BoAuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/bo/v1/auth")
@RequiredArgsConstructor
@Tag(name = "BO Auth", description = "Web UI login (AUTH-0100)")
public class BoAuthController extends AbstractRestController {

    private final BoAuthService boAuthService;

    @Operation(summary = "Log in with user ID and password", description = "Returns data.access_token for the web UI session")
    @PostMapping("/login")
    public ResponseEntity<ApiResponse<AuthResponse>> login(@Valid @RequestBody BoLoginRequest request) {
        return ok(boAuthService.login(request));
    }

    @Operation(summary = "Get a new access token with the refresh token",
            description = "Returns the same shape as login. 401 when the refresh token is no longer valid.")
    @PostMapping("/refresh")
    public ResponseEntity<ApiResponse<AuthResponse>> refresh(@Valid @RequestBody BoRefreshRequest request) {
        return ok(boAuthService.refresh(request));
    }
}
