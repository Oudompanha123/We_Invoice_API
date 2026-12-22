package com.spring.app.payload.openapi;

import jakarta.validation.constraints.NotBlank;

public record ErpTokenRequest(
        @NotBlank(message = "client_id is required") String clientId,
        @NotBlank(message = "client_secret is required") String clientSecret
) {
}
