package com.spring.app.payload.bo;

import jakarta.validation.constraints.NotBlank;

/** Web UI login: { "user_id": "...", "password": "..." } */
public record BoLoginRequest(
        @NotBlank(message = "User ID is required") String userId,
        @NotBlank(message = "Password is required") String password
) {
}
