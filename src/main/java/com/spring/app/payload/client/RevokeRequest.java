package com.spring.app.payload.client;

import jakarta.validation.constraints.NotBlank;

public record RevokeRequest(@NotBlank(message = "member_id is required") String memberId) {
}
