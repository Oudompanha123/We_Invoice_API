package com.spring.app.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.spring.app.support.IntegrationTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.util.UriComponentsBuilder;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** The /connect flow used by the web UI's demo page, end to end. */
class ClientConnectApiTest extends IntegrationTestBase {

    private static final String BASE = "/openapi/api/client/v1";
    private static final String CLIENT_ID = "testclient";
    private static final String REDIRECT = "http://localhost:3000/callback";

    private String clientToken() throws Exception {
        MvcResult result = mvc.perform(post(BASE + "/auth/token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("client_id", CLIENT_ID, "client_secret", "testsecret"))))
                .andExpect(status().isOk())
                .andReturn();
        return body(result).path("data").path("access_token").asText();
    }

    private MvcResult submitSignIn(String clientId, String redirect, String userId, String password) throws Exception {
        return mvc.perform(post(BASE + "/auth/authorize")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("clientId", clientId)
                        .param("redirectUrl", redirect)
                        .param("user_id", userId)
                        .param("password", password))
                .andReturn();
    }

    private String code(Company company) throws Exception {
        MvcResult result = submitSignIn(CLIENT_ID, REDIRECT, company.userId(), COMPANY_PASSWORD);
        assertThat(result.getResponse().getStatus()).isEqualTo(302);
        String location = result.getResponse().getHeader("Location");
        assertThat(location).startsWith(REDIRECT + "?code=");
        return UriComponentsBuilder.fromUriString(location).build().getQueryParams().getFirst("code");
    }

    private String connect(String token, String code) throws Exception {
        MvcResult result = mvc.perform(post(BASE + "/auth/connect")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("code", code))))
                .andExpect(status().isOk())
                .andReturn();
        return body(result).path("data").path("business_info").path("member_id").asText();
    }

    private Company companyWithInvoice() throws Exception {
        Company company = registerCompany();
        String erpToken = erpToken(generateApiKey(company));
        Map<String, Object> invoice = new HashMap<>();
        invoice.put("invoice_no", "INV-C-001");
        invoice.put("invoice_date", "2026-12-05");
        invoice.put("amount", 120.0);
        invoice.put("vat_amount", 12.0);
        invoice.put("currency_code", "USD");
        invoice.put("status", "VALID");
        invoice.put("customer_name", "Sok Dara");
        pushInvoices(erpToken, List.of(invoice)).andExpect(status().isOk());
        return company;
    }

    @Test
    void fullFlowConnectListDownloadRevoke() throws Exception {
        Company company = companyWithInvoice();
        String token = clientToken();

        // Sign-in page renders and names the client
        String page = mvc.perform(get(BASE + "/auth/authorize").param("clientId", CLIENT_ID).param("redirectUrl", REDIRECT))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(page).contains("Demo client").contains("name=\"user_id\"");

        MvcResult connected = mvc.perform(post(BASE + "/auth/connect")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("code", code(company)))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CONNECTED"))
                .andExpect(jsonPath("$.data.business_info.erp_systems[0].system_name").value(company.systemName()))
                .andReturn();
        String memberId = body(connected).path("data").path("business_info").path("member_id").asText();
        assertThat(memberId).startsWith("mbr_");

        // Documents, in the camelCase shape the demo page reads
        JsonNode docs = body(mvc.perform(get(BASE + "/documents")
                        .header("Authorization", bearer(token))
                        .header("X-Member-Id", memberId))
                .andExpect(status().isOk())
                .andReturn()).path("data").path("content");
        assertThat(docs).hasSize(1);
        JsonNode doc = docs.get(0);
        assertThat(doc.path("documentNumber").asText()).isEqualTo("INV-C-001");
        assertThat(doc.path("documentDate").asText()).isEqualTo("2026-12-05");
        assertThat(doc.path("amount").asDouble()).isEqualTo(120.0);
        String documentId = doc.path("documentId").asText();

        MvcResult pdf = mvc.perform(get(BASE + "/documents/download/" + documentId)
                        .header("Authorization", bearer(token))
                        .header("X-Member-Id", memberId))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andReturn();
        byte[] bytes = pdf.getResponse().getContentAsByteArray();
        assertThat(new String(bytes, 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");

        // Revoke: the member can no longer be read
        mvc.perform(post(BASE + "/auth/revoke")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("member_id", memberId))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("REVOKED"));
        mvc.perform(get(BASE + "/documents")
                        .header("Authorization", bearer(token))
                        .header("X-Member-Id", memberId))
                .andExpect(status().isForbidden());

        // Connecting again reuses the same member id
        assertThat(connect(token, code(company))).isEqualTo(memberId);
    }

    @Test
    void codeWorksOnceOnly() throws Exception {
        Company company = registerCompany();
        String token = clientToken();
        String code = code(company);
        connect(token, code);
        mvc.perform(post(BASE + "/auth/connect")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("code", code))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void wrongClientSecretIsRejected() throws Exception {
        mvc.perform(post(BASE + "/auth/token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("client_id", CLIENT_ID, "client_secret", "nope"))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void unregisteredRedirectOrClientIsRefused() throws Exception {
        mvc.perform(get(BASE + "/auth/authorize").param("clientId", CLIENT_ID)
                        .param("redirectUrl", "https://evil.example/callback"))
                .andExpect(status().isBadRequest());
        mvc.perform(get(BASE + "/auth/authorize").param("clientId", "nobody").param("redirectUrl", REDIRECT))
                .andExpect(status().isBadRequest());

        Company company = registerCompany();
        MvcResult result = submitSignIn(CLIENT_ID, "https://evil.example/callback", company.userId(), COMPANY_PASSWORD);
        assertThat(result.getResponse().getStatus()).isEqualTo(400);
        assertThat(result.getResponse().getHeader("Location")).isNull();
    }

    @Test
    void badPasswordAndAdminLoginShowAnErrorInsteadOfRedirecting() throws Exception {
        Company company = registerCompany();
        MvcResult bad = submitSignIn(CLIENT_ID, REDIRECT, company.userId(), "Wrong@123");
        assertThat(bad.getResponse().getStatus()).isEqualTo(400);
        assertThat(bad.getResponse().getContentAsString()).contains("Invalid user ID or password");

        MvcResult admin = submitSignIn(CLIENT_ID, REDIRECT, ADMIN_ID, ADMIN_PASSWORD);
        assertThat(admin.getResponse().getStatus()).isEqualTo(400);
        assertThat(admin.getResponse().getContentAsString()).contains("Only company accounts");
    }

    @Test
    void signInPageEscapesUserInput() throws Exception {
        MvcResult result = submitSignIn(CLIENT_ID, REDIRECT, "<script>x</script>", "x");
        assertThat(result.getResponse().getContentAsString()).doesNotContain("<script>x</script>")
                .contains("&lt;script&gt;");
    }

    @Test
    void documentsNeedAClientTokenAndOwnMember() throws Exception {
        Company company = companyWithInvoice();
        String token = clientToken();
        String memberId = connect(token, code(company));

        // A company (back-office) token cannot use the client API
        mvc.perform(get(BASE + "/documents").header("Authorization", bearer(company.token()))
                        .header("X-Member-Id", memberId))
                .andExpect(status().isForbidden());
        // No member header
        mvc.perform(get(BASE + "/documents").header("Authorization", bearer(token)))
                .andExpect(status().isBadRequest());
        // Unknown member
        mvc.perform(get(BASE + "/documents").header("Authorization", bearer(token)).header("X-Member-Id", "mbr_nope"))
                .andExpect(status().isNotFound());
        // Another company's invoice id looks missing
        Company other = companyWithInvoice();
        String otherMember = connect(token, code(other));
        String otherDoc = body(mvc.perform(get(BASE + "/documents").header("Authorization", bearer(token))
                        .header("X-Member-Id", otherMember)).andReturn())
                .path("data").path("content").get(0).path("documentId").asText();
        mvc.perform(get(BASE + "/documents/download/" + otherDoc)
                        .header("Authorization", bearer(token)).header("X-Member-Id", memberId))
                .andExpect(status().isNotFound());
    }
}
