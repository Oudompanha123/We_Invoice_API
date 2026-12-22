package com.spring.app.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Boots the whole application against in-memory H2, with a JWT key pair and an upload
 * folder made for this run. All test classes share one context, so each test creates
 * its own users and ERP systems with unique names (see {@link #unique(String)}).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public abstract class IntegrationTestBase {

    protected static final String ADMIN_ID = "admin";
    protected static final String ADMIN_PASSWORD = "Admin@12345";
    protected static final String COMPANY_PASSWORD = "Company@123";

    private static final AtomicInteger SEQ = new AtomicInteger();
    private static final Path RUN_DIR;

    static {
        // Same as SpringAppApplication.main: UTC before anything reads the default zone
        com.spring.app.SpringAppApplication.useUtc();
        try {
            RUN_DIR = Files.createTempDirectory("we-invoice-test");
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            KeyPair pair = generator.generateKeyPair();
            Files.writeString(RUN_DIR.resolve("private.pem"), pem("PRIVATE KEY", pair.getPrivate().getEncoded()));
            Files.writeString(RUN_DIR.resolve("public.pem"), pem("PUBLIC KEY", pair.getPublic().getEncoded()));
            Files.createDirectories(RUN_DIR.resolve("uploads"));
        } catch (Exception e) {
            throw new IllegalStateException("Test setup failed", e);
        }
    }

    @DynamicPropertySource
    static void runProperties(DynamicPropertyRegistry registry) {
        registry.add("jwt.private-key", () -> RUN_DIR.resolve("private.pem").toUri().toString());
        registry.add("jwt.public-key", () -> RUN_DIR.resolve("public.pem").toUri().toString());
        registry.add("file.server-path", () -> RUN_DIR.resolve("uploads").toString());
    }

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected ObjectMapper objectMapper;

    private static String pem(String type, byte[] der) {
        return "-----BEGIN " + type + "-----\n"
                + Base64.getMimeEncoder(64, "\n".getBytes()).encodeToString(der)
                + "\n-----END " + type + "-----\n";
    }

    /** A name no other test uses, e.g. "acme7". */
    protected static String unique(String prefix) {
        return prefix + SEQ.incrementAndGet();
    }

    protected String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }

    protected JsonNode body(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    protected static String bearer(String token) {
        return "Bearer " + token;
    }

    /** data of a successful login: access_token, refresh_token, ... */
    protected JsonNode loginData(String userId, String password) throws Exception {
        MvcResult result = mvc.perform(post("/api/bo/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("user_id", userId, "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        return body(result).path("data");
    }

    protected String login(String userId, String password) throws Exception {
        return loginData(userId, password).path("access_token").asText();
    }

    protected String adminToken() throws Exception {
        return login(ADMIN_ID, ADMIN_PASSWORD);
    }

    /** An ERP system registered by the admin, with its company login. */
    protected record Company(long erpId, String userId, String systemName, String vatTin, String token) {
    }

    protected Company registerCompany() throws Exception {
        String userId = unique("co");
        String systemName = unique("ERP ");
        String vatTin = unique("K001-");
        MvcResult result = mvc.perform(post("/api/bo/v1/erp-system")
                        .header("Authorization", bearer(adminToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "company_name", "Company " + userId,
                                "vat_tin", vatTin,
                                "system_name", systemName,
                                "api_endpoint", "https://erp.example.com/callback",
                                "user_id", userId,
                                "password", COMPANY_PASSWORD))))
                .andExpect(status().isCreated())
                .andReturn();
        long erpId = body(result).path("data").path("id").asLong();
        return new Company(erpId, userId, systemName, vatTin, login(userId, COMPANY_PASSWORD));
    }

    /** client_id and client_secret for an ERP system, generated by its company login. */
    protected record ClientCredentials(String clientId, String clientSecret) {
    }

    protected ClientCredentials generateApiKey(Company company) throws Exception {
        MvcResult result = mvc.perform(get("/api/bo/v1/erp-system/api-key/generate")
                        .param("erp_sys_id", String.valueOf(company.erpId()))
                        .header("Authorization", bearer(company.token())))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode data = body(result).path("data");
        return new ClientCredentials(data.path("client_id").asText(), data.path("client_secret").asText());
    }

    protected String erpToken(ClientCredentials credentials) throws Exception {
        MvcResult result = mvc.perform(post("/openapi/api/erp/v1/auth/token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("client_id", credentials.clientId(),
                                "client_secret", credentials.clientSecret()))))
                .andExpect(status().isOk())
                .andReturn();
        return body(result).path("data").path("access_token").asText();
    }

    protected ResultActions pushInvoices(String erpToken, Object invoices) throws Exception {
        return mvc.perform(post("/openapi/api/erp/v1/invoices")
                .header("Authorization", bearer(erpToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("invoices", invoices))));
    }

    /** Decoded payload of a JWT, to check the claims the web UI reads. */
    protected JsonNode jwtClaims(String token) throws Exception {
        String payload = token.split("\\.")[1];
        return objectMapper.readTree(Base64.getUrlDecoder().decode(payload));
    }
}
