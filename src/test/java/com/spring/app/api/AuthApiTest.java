package com.spring.app.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.spring.app.support.IntegrationTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AuthApiTest extends IntegrationTestBase {

    @Test
    void loginReturnsSnakeCaseTokensAndScopeClaim() throws Exception {
        JsonNode data = loginData(ADMIN_ID, ADMIN_PASSWORD);

        assertThat(data.path("access_token").asText()).isNotBlank();
        assertThat(data.path("refresh_token").asText()).isNotBlank();
        assertThat(data.path("token_type").asText()).isEqualTo("Bearer");
        assertThat(data.path("expires_in").asLong()).isEqualTo(7200);

        JsonNode claims = jwtClaims(data.path("access_token").asText());
        assertThat(claims.path("scope").asText()).isEqualTo("SYS_ADMIN");
        assertThat(claims.path("exp").asLong()).isPositive();
    }

    @Test
    void companyLoginHasUserScope() throws Exception {
        Company company = registerCompany();
        assertThat(jwtClaims(company.token()).path("scope").asText()).isEqualTo("USER");
    }

    @Test
    void wrongPasswordIs400SoTheUiKeepsTheMessage() throws Exception {
        mvc.perform(post("/api/bo/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("user_id", ADMIN_ID, "password", "wrong"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status.code").value(400))
                .andExpect(jsonPath("$.status.message").value("Invalid username or password"));
    }

    @Test
    void missingUserIdIsValidationError() throws Exception {
        mvc.perform(post("/api/bo/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("password", "x"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status.message").value("User ID is required"));
    }

    @Test
    void refreshTokenGivesANewAccessToken() throws Exception {
        String refreshToken = loginData(ADMIN_ID, ADMIN_PASSWORD).path("refresh_token").asText();

        String newAccess = body(mvc.perform(post("/api/bo/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("refresh_token", refreshToken))))
                .andExpect(status().isOk())
                .andReturn()).path("data").path("access_token").asText();

        mvc.perform(get("/api/bo/v1/profile").header("Authorization", bearer(newAccess)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user_id").value(ADMIN_ID));
    }

    @Test
    void anAccessTokenCannotBeUsedToRefresh() throws Exception {
        mvc.perform(post("/api/bo/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("refresh_token", adminToken()))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void aRefreshTokenCannotCallTheApi() throws Exception {
        String refreshToken = loginData(ADMIN_ID, ADMIN_PASSWORD).path("refresh_token").asText();
        mvc.perform(get("/api/bo/v1/profile").header("Authorization", bearer(refreshToken)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void apiNeedsAToken() throws Exception {
        mvc.perform(get("/api/bo/v1/invoices")).andExpect(status().isUnauthorized());
    }

    @Test
    void selfRegistrationIsGone() throws Exception {
        // Not public any more
        mvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("username", "x", "email", "x@x.com", "password", "secret123"))))
                .andExpect(status().isUnauthorized());
        // And not there even when signed in
        mvc.perform(post("/api/v1/auth/register")
                        .header("Authorization", bearer(adminToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("username", "x", "email", "x@x.com", "password", "secret123"))))
                .andExpect(status().isNotFound());
    }

    @Test
    void corsAllowsTheUiHeaders() throws Exception {
        mvc.perform(options("/api/bo/v1/invoices")
                        .header("Origin", "http://localhost:3000")
                        .header("Access-Control-Request-Method", "GET")
                        .header("Access-Control-Request-Headers", "authorization,x-api-id,x-request-id"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:3000"));
    }
}
