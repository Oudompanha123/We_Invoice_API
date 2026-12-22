package com.spring.app.payload.client;

import jakarta.validation.constraints.NotBlank;

public record ConnectRequest(@NotBlank(message = "code is required") String code) {
}
