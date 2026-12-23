package com.spring.app.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.spring.app.service.webhook.WebhookDispatcher;
import com.spring.app.service.webhook.WebhookSigner;
import com.spring.app.support.IntegrationTestBase;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** invoice.received / invoice.updated webhooks to the customer's ERP, signed with its API key. */
class WebhookApiTest extends IntegrationTestBase {

    @Autowired
    WebhookDispatcher dispatcher;

    /** A request the fake ERP received */
    record Received(Map<String, String> headers, String body) {
    }

    private HttpServer erp;
    private final List<Received> received = new CopyOnWriteArrayList<>();
    private final AtomicInteger answer = new AtomicInteger(200);

    @BeforeEach
    void startFakeErp() throws Exception {
        erp = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        erp.createContext("/hook", exchange -> {
            Map<String, String> headers = new HashMap<>();
            exchange.getRequestHeaders().forEach((k, v) -> headers.put(k.toLowerCase(), v.get(0)));
            received.add(new Received(headers, new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)));
            exchange.sendResponseHeaders(answer.get(), -1);
            exchange.close();
        });
        erp.start();
    }

    @AfterEach
    void stopFakeErp() {
        erp.stop(0);
    }

    private String hookUrl() {
        return "http://127.0.0.1:" + erp.getAddress().getPort() + "/hook";
    }

    /** Sets the company's Webhook URL (a company may change only this) and returns its API key. */
    private String useWebhook(Company company) throws Exception {
        JsonNode data = body(mvc.perform(patch("/api/bo/v1/erp-system/" + company.erpId())
                        .header("Authorization", bearer(company.token()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("api_endpoint", hookUrl()))))
                .andExpect(status().isOk()).andReturn()).path("data");
        assertThat(data.path("api_endpoint").asText()).isEqualTo(hookUrl());
        return data.path("api_key").asText();
    }

    private static Map<String, Object> invoice(String no, String customerTin, String status) {
        Map<String, Object> m = new HashMap<>();
        m.put("invoice_no", no);
        m.put("invoice_date", "2026-12-10");
        m.put("amount", 110);
        m.put("vat_amount", 10);
        m.put("currency_code", "USD");
        m.put("status", status);
        m.put("customer_name", "Buyer Co.");
        m.put("customer_tax_id", customerTin);
        m.put("items", List.of(Map.of("description", "Guard service", "quantity", 1, "unit_price", 100)));
        return m;
    }

    private JsonNode deliveries(Company company, String token) throws Exception {
        return body(mvc.perform(get("/api/bo/v1/erp-system/" + company.erpId() + "/webhook/deliveries")
                .header("Authorization", bearer(token))).andExpect(status().isOk()).andReturn()).path("data");
    }

    @Test
    void theCustomersErpHearsAboutReceivedInvoicesAndStatusChanges() throws Exception {
        Company seller = registerCompany();
        Company buyer = registerCompany();
        String buyerKey = useWebhook(buyer);
        String sellerErp = erpToken(generateApiKey(seller));

        pushInvoices(sellerErp, List.of(invoice("WH-001", buyer.vatTin(), "IN_PROCESS"))).andExpect(status().isOk());
        assertThat(received).isEmpty(); // queued with the push, sent by the dispatcher
        dispatcher.dispatchDue();

        assertThat(received).hasSize(1);
        Received call = received.get(0);
        assertThat(call.headers().get("x-weinvoice-event")).isEqualTo("invoice.received");
        assertThat(call.headers().get("user-agent")).startsWith("WeInvoice-Webhook/");
        long timestamp = Long.parseLong(call.headers().get("x-weinvoice-timestamp"));
        assertThat(call.headers().get("x-weinvoice-signature"))
                .isEqualTo(WebhookSigner.signature(buyerKey, timestamp, call.body()));

        JsonNode event = objectMapper.readTree(call.body());
        assertThat(event.path("id").asText()).isEqualTo(call.headers().get("x-weinvoice-event-id")).startsWith("evt_");
        assertThat(event.path("type").asText()).isEqualTo("invoice.received");
        JsonNode inv = event.path("data").path("invoice");
        assertThat(inv.path("invoice_no").asText()).isEqualTo("WH-001");
        assertThat(inv.path("customer_tax_id").asText()).isEqualTo(buyer.vatTin());
        assertThat(inv.path("status").asText()).isEqualTo("IN_PROCESS");
        assertThat(inv.path("items").get(0).path("amount").decimalValue()).isEqualByComparingTo("100");
        assertThat(event.path("data").path("sender").path("tax_id").asText()).isEqualTo(seller.vatTin());

        // Same invoice again: nothing new for the buyer
        pushInvoices(sellerErp, List.of(invoice("WH-001", buyer.vatTin(), "IN_PROCESS"))).andExpect(status().isOk());
        dispatcher.dispatchDue();
        assertThat(received).hasSize(1);

        // Status change: invoice.updated with the previous status
        pushInvoices(sellerErp, List.of(invoice("WH-001", buyer.vatTin(), "PAID"))).andExpect(status().isOk());
        dispatcher.dispatchDue();
        assertThat(received).hasSize(2);
        JsonNode update = objectMapper.readTree(received.get(1).body());
        assertThat(update.path("type").asText()).isEqualTo("invoice.updated");
        assertThat(update.path("data").path("previous_status").asText()).isEqualTo("IN_PROCESS");
        assertThat(update.path("data").path("invoice").path("status").asText()).isEqualTo("PAID");

        // The buyer sees its deliveries; the seller cannot see the buyer's
        JsonNode list = deliveries(buyer, buyer.token());
        assertThat(list).hasSize(2);
        assertThat(list.get(0).path("status").asText()).isEqualTo("DELIVERED");
        assertThat(list.get(0).path("last_status_code").asInt()).isEqualTo(200);
        mvc.perform(get("/api/bo/v1/erp-system/" + buyer.erpId() + "/webhook/deliveries")
                        .header("Authorization", bearer(seller.token())))
                .andExpect(status().isNotFound());
    }

    @Test
    void failedCallsAreRetriedLaterAndCanBeRetriedByHand() throws Exception {
        Company seller = registerCompany();
        Company buyer = registerCompany();
        useWebhook(buyer);
        answer.set(500);

        pushInvoices(erpToken(generateApiKey(seller)), List.of(invoice("WH-500", buyer.vatTin(), "VALID")))
                .andExpect(status().isOk());
        dispatcher.dispatchDue();
        assertThat(received).hasSize(1);

        JsonNode d = deliveries(buyer, buyer.token()).get(0);
        assertThat(d.path("status").asText()).isEqualTo("PENDING");
        assertThat(d.path("attempts").asInt()).isEqualTo(1);
        assertThat(d.path("last_status_code").asInt()).isEqualTo(500);
        assertThat(d.path("next_attempt_at").asText()).isNotBlank();

        // Not due yet: no second call
        dispatcher.dispatchDue();
        assertThat(received).hasSize(1);

        // Only a FAILED delivery can be queued again by hand
        mvc.perform(post("/api/bo/v1/erp-system/" + buyer.erpId() + "/webhook/deliveries/" + d.path("id").asLong() + "/retry")
                        .header("Authorization", bearer(buyer.token())))
                .andExpect(status().isBadRequest());
    }

    @Test
    void noWebhookForOwnInvoicesOrWithoutAUrl() throws Exception {
        Company seller = registerCompany();
        Company buyerWithoutUrl = registerCompany();
        String sellerErp = erpToken(generateApiKey(seller));
        useWebhook(seller);

        pushInvoices(sellerErp, List.of(
                invoice("WH-SELF", seller.vatTin(), "VALID"),          // the company billing itself
                invoice("WH-NOURL", buyerWithoutUrl.vatTin(), "VALID"), // the customer has no Webhook URL
                invoice("WH-UNKNOWN", "X999-000000000", "VALID")))      // not a We-Invoice company
                .andExpect(status().isOk());
        dispatcher.dispatchDue();
        assertThat(received).isEmpty();
    }

    @Test
    void testEventAndNewApiKey() throws Exception {
        Company company = registerCompany();
        String oldKey = useWebhook(company);

        JsonNode test = body(mvc.perform(post("/api/bo/v1/erp-system/" + company.erpId() + "/webhook/test")
                        .header("Authorization", bearer(company.token())))
                .andExpect(status().isOk()).andReturn()).path("data");
        assertThat(test.path("delivered").asBoolean()).isTrue();
        assertThat(test.path("status_code").asInt()).isEqualTo(200);
        assertThat(received.get(0).headers().get("x-weinvoice-event")).isEqualTo("ping");

        String newKey = body(mvc.perform(post("/api/bo/v1/erp-system/" + company.erpId() + "/api-key/regenerate")
                        .header("Authorization", bearer(company.token())))
                .andExpect(status().isOk()).andReturn()).path("data").path("api_key").asText();
        assertThat(newKey).isNotBlank().isNotEqualTo(oldKey);

        mvc.perform(post("/api/bo/v1/erp-system/" + company.erpId() + "/webhook/test")
                        .header("Authorization", bearer(company.token())))
                .andExpect(status().isOk());
        Received second = received.get(1);
        long ts = Long.parseLong(second.headers().get("x-weinvoice-timestamp"));
        assertThat(second.headers().get("x-weinvoice-signature")).isEqualTo(WebhookSigner.signature(newKey, ts, second.body()));
    }

    @Test
    void webhookUrlMustBeAnHttpUrl() throws Exception {
        Company company = registerCompany();
        mvc.perform(patch("/api/bo/v1/erp-system/" + company.erpId())
                        .header("Authorization", bearer(company.token()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("api_endpoint", "ftp://erp.example.com/hook"))))
                .andExpect(status().isBadRequest());
        // No scheme: https:// is assumed
        mvc.perform(patch("/api/bo/v1/erp-system/" + company.erpId())
                        .header("Authorization", bearer(company.token()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("api_endpoint", "erp.example.com/we-invoice/hook"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.api_endpoint").value("https://erp.example.com/we-invoice/hook"));
    }
}
