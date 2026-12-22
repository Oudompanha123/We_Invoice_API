package com.spring.app.payload.bo;

import jakarta.validation.constraints.NotBlank;

/** { "refresh_token": "..." } from the login response. */
public record BoRefreshRequest(@NotBlank(message = "refresh_token is required") String refreshToken) {
}
