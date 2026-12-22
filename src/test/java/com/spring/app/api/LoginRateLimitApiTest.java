package com.spring.app.api;

import com.spring.app.support.IntegrationTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class LoginRateLimitApiTest extends IntegrationTestBase {

    private ResultActions attempt(String userId, String password) throws Exception {
        return mvc.perform(post("/api/bo/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("user_id", userId, "password", password))));
    }

    @Test
    void fiveWrongPasswordsBlockTheAccountEvenForTheRightOne() throws Exception {
        Company company = registerCompany();
        for (int i = 0; i < 5; i++) {
            attempt(company.userId(), "Wrong@123").andExpect(status().isBadRequest());
        }
        attempt(company.userId(), COMPANY_PASSWORD)
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.status.message").value(org.hamcrest.Matchers.startsWith("Too many failed sign-in attempts")));

        // The /connect popup uses the same counters
        mvc.perform(post("/openapi/api/client/v1/auth/authorize")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("clientId", "testclient")
                        .param("redirectUrl", "http://localhost:3000/callback")
                        .param("user_id", company.userId())
                        .param("password", COMPANY_PASSWORD))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().doesNotExist("Location"));
    }

    @Test
    void aSuccessfulLoginResetsTheCount() throws Exception {
        Company company = registerCompany();
        for (int i = 0; i < 4; i++) attempt(company.userId(), "Wrong@123").andExpect(status().isBadRequest());
        attempt(company.userId(), COMPANY_PASSWORD).andExpect(status().isOk());
        for (int i = 0; i < 4; i++) attempt(company.userId(), "Wrong@123").andExpect(status().isBadRequest());
        attempt(company.userId(), COMPANY_PASSWORD).andExpect(status().isOk());
    }

    @Test
    void unknownUserIdsAreLimitedTheSameWay() throws Exception {
        String nobody = unique("nobody");
        for (int i = 0; i < 5; i++) attempt(nobody, "Wrong@123").andExpect(status().isBadRequest());
        attempt(nobody, "Wrong@123").andExpect(status().isTooManyRequests());
    }

    @Test
    void erpTokenGuessingIsLimited() throws Exception {
        Company company = registerCompany();
        ClientCredentials creds = generateApiKey(company);
        for (int i = 0; i < 5; i++) {
            mvc.perform(post("/openapi/api/erp/v1/auth/token").contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("client_id", creds.clientId(), "client_secret", "guess" + i))))
                    .andExpect(status().isUnauthorized());
        }
        mvc.perform(post("/openapi/api/erp/v1/auth/token").contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("client_id", creds.clientId(), "client_secret", creds.clientSecret()))))
                .andExpect(status().isTooManyRequests());
    }
}
