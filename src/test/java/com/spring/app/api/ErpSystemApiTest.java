package com.spring.app.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.spring.app.support.IntegrationTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ErpSystemApiTest extends IntegrationTestBase {

    private Map<String, String> registration(String userId, String password) {
        return Map.of(
                "company_name", "Acme Co., Ltd",
                "vat_tin", unique("K009-"),
                "system_name", unique("Odoo "),
                "api_endpoint", "https://erp.acme.com/callback",
                "user_id", userId,
                "password", password);
    }

    @Test
    void adminRegistersAnErpSystemAndItsCompanyLoginWorks() throws Exception {
        Company company = registerCompany();

        mvc.perform(get("/api/bo/v1/profile").header("Authorization", bearer(company.token())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user_id").value(company.userId()))
                .andExpect(jsonPath("$.data.company_name").value("Company " + company.userId()));
    }

    @Test
    void registrationReturnsTheErpShapeTheUiReads() throws Exception {
        String userId = unique("shape");
        mvc.perform(post("/api/bo/v1/erp-system")
                        .header("Authorization", bearer(adminToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(registration(userId, COMPANY_PASSWORD))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.id").isNumber())
                .andExpect(jsonPath("$.data.system_name").isString())
                .andExpect(jsonPath("$.data.vat_tin").isString())
                .andExpect(jsonPath("$.data.api_key").isString())
                .andExpect(jsonPath("$.data.status").value("ACTIVE"))
                .andExpect(jsonPath("$.data.register_date").isString())
                .andExpect(jsonPath("$.data.client_id").isEmpty());
    }

    @Test
    void weakPasswordIsRejectedWithAReadableMessage() throws Exception {
        mvc.perform(post("/api/bo/v1/erp-system")
                        .header("Authorization", bearer(adminToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(registration(unique("weak"), "weak"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status.message").value(
                        "Password must be at least 8 characters with upper and lower case letters, a number and a symbol"));
    }

    @Test
    void userIdMustBeFree() throws Exception {
        Company company = registerCompany();
        mvc.perform(post("/api/bo/v1/erp-system")
                        .header("Authorization", bearer(adminToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(registration(company.userId(), COMPANY_PASSWORD))))
                .andExpect(status().isConflict());
    }

    @Test
    void companyLoginCannotRegisterOrDelete() throws Exception {
        Company company = registerCompany();
        mvc.perform(post("/api/bo/v1/erp-system")
                        .header("Authorization", bearer(company.token()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(registration(unique("nope"), COMPANY_PASSWORD))))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/bo/v1/erp-system/{id}", company.erpId())
                        .header("Authorization", bearer(company.token())))
                .andExpect(status().isForbidden());
    }

    @Test
    void companySeesOnlyItsOwnErpSystems() throws Exception {
        Company mine = registerCompany();
        Company other = registerCompany();

        JsonNode list = body(mvc.perform(get("/api/bo/v1/erp-system")
                        .header("Authorization", bearer(mine.token())))
                .andExpect(status().isOk())
                .andReturn()).path("data");
        assertThat(list.path("erp_systems")).hasSize(1);
        assertThat(list.path("erp_systems").get(0).path("id").asLong()).isEqualTo(mine.erpId());
        assertThat(list.path("pagination").path("total_elements").asLong()).isEqualTo(1);

        mvc.perform(get("/api/bo/v1/erp-system/erp-system-names").header("Authorization", bearer(mine.token())))
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].system_name").value(mine.systemName()));

        // Another company's ERP system looks the same as a missing one
        mvc.perform(patch("/api/bo/v1/erp-system/{id}", other.erpId())
                        .header("Authorization", bearer(mine.token()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("api_endpoint", "https://x.example.com/cb"))))
                .andExpect(status().isNotFound());
    }

    @Test
    void companyMayChangeOnlyTheApiEndpoint() throws Exception {
        Company company = registerCompany();

        // What the UI sends: read-only fields unchanged, new endpoint
        mvc.perform(patch("/api/bo/v1/erp-system/{id}", company.erpId())
                        .header("Authorization", bearer(company.token()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "company_name", "Company " + company.userId(),
                                "vat_tin", company.vatTin(),
                                "system_name", company.systemName(),
                                "api_endpoint", "https://erp.example.com/v2/callback"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.api_endpoint").value("https://erp.example.com/v2/callback"));

        mvc.perform(patch("/api/bo/v1/erp-system/{id}", company.erpId())
                        .header("Authorization", bearer(company.token()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("system_name", "Renamed"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCanRenameButNotToADuplicate() throws Exception {
        Company a = registerCompany();
        String newName = unique("Renamed ");
        mvc.perform(patch("/api/bo/v1/erp-system/{id}", a.erpId())
                        .header("Authorization", bearer(adminToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("system_name", newName))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.system_name").value(newName));

        // Same VAT TIN and system name as another active ERP system
        Company b = registerCompany();
        mvc.perform(patch("/api/bo/v1/erp-system/{id}", a.erpId())
                        .header("Authorization", bearer(adminToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("vat_tin", b.vatTin(), "system_name", b.systemName()))))
                .andExpect(status().isConflict());
    }

    @Test
    void listSupportsSearchFilterSortAndPaging() throws Exception {
        Company a = registerCompany();
        registerCompany();
        String admin = adminToken();

        mvc.perform(get("/api/bo/v1/erp-system").header("Authorization", bearer(admin))
                        .param("search_value", a.userId()))
                .andExpect(jsonPath("$.data.erp_systems.length()").value(1))
                .andExpect(jsonPath("$.data.erp_systems[0].id").value(a.erpId()));

        mvc.perform(get("/api/bo/v1/erp-system").header("Authorization", bearer(admin))
                        .param("erp_system", a.systemName()))
                .andExpect(jsonPath("$.data.erp_systems.length()").value(1));

        mvc.perform(get("/api/bo/v1/erp-system").header("Authorization", bearer(admin))
                        .param("page_number", "0").param("page_size", "1").param("sort_columns", "systemName:asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.erp_systems.length()").value(1))
                .andExpect(jsonPath("$.data.pagination.size").value(1))
                .andExpect(jsonPath("$.data.pagination.current_page").value(0))
                .andExpect(jsonPath("$.data.pagination.first").value(true));

        mvc.perform(get("/api/bo/v1/erp-system").header("Authorization", bearer(admin))
                        .param("sort_columns", "password:asc"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void generatedSecretIsShownOnceThenMasked() throws Exception {
        Company company = registerCompany();
        ClientCredentials credentials = generateApiKey(company);
        assertThat(credentials.clientId()).startsWith("erp_");
        assertThat(credentials.clientSecret()).hasSizeGreaterThan(30);

        JsonNode erp = body(mvc.perform(get("/api/bo/v1/erp-system")
                        .header("Authorization", bearer(company.token())))
                .andReturn()).path("data").path("erp_systems").get(0);
        assertThat(erp.path("client_id").asText()).isEqualTo(credentials.clientId());
        assertThat(erp.path("client_secret").asText())
                .startsWith("****")
                .endsWith(credentials.clientSecret().substring(credentials.clientSecret().length() - 4))
                .isNotEqualTo(credentials.clientSecret());

        // A new secret keeps the client id and replaces the secret
        ClientCredentials rotated = generateApiKey(company);
        assertThat(rotated.clientId()).isEqualTo(credentials.clientId());
        mvc.perform(post("/openapi/api/erp/v1/auth/token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("client_id", credentials.clientId(), "client_secret", credentials.clientSecret()))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void deletedErpSystemDisappears() throws Exception {
        Company company = registerCompany();
        mvc.perform(delete("/api/bo/v1/erp-system/{id}", company.erpId())
                        .header("Authorization", bearer(adminToken())))
                .andExpect(status().isOk());

        mvc.perform(get("/api/bo/v1/erp-system").header("Authorization", bearer(company.token())))
                .andExpect(jsonPath("$.data.erp_systems.length()").value(0));
        mvc.perform(delete("/api/bo/v1/erp-system/{id}", company.erpId())
                        .header("Authorization", bearer(adminToken())))
                .andExpect(status().isNotFound());
    }
}
