package com.spring.app.payload.openapi;

public record ErpTokenResponse(String accessToken, String tokenType, long expiresIn) {
}
