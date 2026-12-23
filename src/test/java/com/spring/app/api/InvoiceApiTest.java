package com.spring.app.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.spring.app.support.IntegrationTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class InvoiceApiTest extends IntegrationTestBase {

    private static Map<String, Object> invoice(String no, String date, double amount, String currency, String status) {
        Map<String, Object> m = new HashMap<>();
        m.put("invoice_no", no);
        m.put("invoice_date", date);
        m.put("amount", amount);
        m.put("currency_code", currency);
        m.put("status", status);
        return m;
    }

    /** A company with an ERP token and three invoices: Nov 2, Dec 1 and Dec 10, 2026. */
    private record Seeded(Company company, String erpToken) {
    }

    private Seeded seeded() throws Exception {
        Company company = registerCompany();
        String erpToken = erpToken(generateApiKey(company));

        Map<String, Object> first = invoice("INV-001", "2026-12-01", 150.50, "USD", "VALID");
        first.put("einvoice_id", "EI-AAA-001");
        first.put("customer_name", "Sok Dara");
        first.put("vat_amount", 15.05);
        first.put("issue_date_time", "2026-12-01T09:00:00");
        Map<String, Object> second = invoice("INV-002", "2026-12-10", 400000, "KHR", "IN_PROCESS");
        second.put("customer_name", "Chan Vanna");
        Map<String, Object> third = invoice("INV-003", "2026-11-02", 10, "USD", "PAID");

        pushInvoices(erpToken, List.of(first, second, third))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.received").value(3))
                .andExpect(jsonPath("$.data.created").value(3))
                .andExpect(jsonPath("$.data.updated").value(0));
        return new Seeded(company, erpToken);
    }

    private JsonNode list(String token, String... params) throws Exception {
        var request = get("/api/bo/v1/invoices").header("Authorization", bearer(token));
        for (int i = 0; i < params.length; i += 2) request.param(params[i], params[i + 1]);
        return body(mvc.perform(request).andExpect(status().isOk()).andReturn()).path("data");
    }

    private static List<String> invoiceNos(JsonNode data) {
        List<String> nos = new ArrayList<>();
        data.path("invoices").forEach(i -> nos.add(i.path("invoice_no").asText()));
        return nos;
    }

    @Test
    void pushedInvoicesShowInTheListWithTheUiFields() throws Exception {
        Seeded s = seeded();
        JsonNode data = list(s.company().token(), "start_date", "2026-12-01", "end_date", "2026-12-31");

        assertThat(invoiceNos(data)).containsExactly("INV-002", "INV-001"); // newest first
        JsonNode inv = data.path("invoices").get(1);
        assertThat(inv.path("date").asText()).isEqualTo("2026-12-01");
        assertThat(inv.path("product_id").asText()).isEqualTo(s.company().systemName());
        assertThat(inv.path("einvoice_id").asText()).isEqualTo("EI-AAA-001");
        assertThat(inv.path("amount").decimalValue()).isEqualByComparingTo("150.50");
        assertThat(inv.path("vat_amount").decimalValue()).isEqualByComparingTo("15.05");
        assertThat(inv.path("currency_code").asText()).isEqualTo("USD");
        assertThat(inv.path("status").asText()).isEqualTo("VALID");
        // Seller defaults to the ERP system's company
        assertThat(inv.path("seller_name").asText()).isEqualTo("Company " + s.company().userId());
        assertThat(inv.path("seller_tax_id").asText()).isEqualTo(s.company().vatTin());
        assertThat(data.path("pagination").path("total_elements").asLong()).isEqualTo(2);
    }

    @Test
    void inboxAndSentTabsSplitInvoicesByTheCompanysTin() throws Exception {
        Seeded s = seeded(); // INV-001, INV-002: seller defaults to the company -> Sent
        Map<String, Object> received = invoice("BILL-900", "2026-12-05", 75, "USD", "VALID");
        received.put("seller_name", "Supplier Co.");
        received.put("seller_tax_id", "L001-999999999");
        received.put("customer_tax_id", s.company().vatTin());
        pushInvoices(s.erpToken(), List.of(received)).andExpect(status().isOk());

        String[] december = {"start_date", "2026-12-01", "end_date", "2026-12-31"};
        JsonNode all = list(s.company().token(), december);
        assertThat(invoiceNos(all)).containsExactly("INV-002", "BILL-900", "INV-001");
        assertThat(all.path("counts").path("all").asLong()).isEqualTo(3);
        assertThat(all.path("counts").path("inbox").asLong()).isEqualTo(1);
        assertThat(all.path("counts").path("sent").asLong()).isEqualTo(2);

        JsonNode inbox = list(s.company().token(), "start_date", "2026-12-01", "end_date", "2026-12-31", "direction", "inbox");
        assertThat(invoiceNos(inbox)).containsExactly("BILL-900");
        assertThat(inbox.path("counts").path("all").asLong()).isEqualTo(3);

        JsonNode sent = list(s.company().token(), "start_date", "2026-12-01", "end_date", "2026-12-31", "direction", "SENT");
        assertThat(invoiceNos(sent)).containsExactly("INV-002", "INV-001");

        mvc.perform(get("/api/bo/v1/invoices").header("Authorization", bearer(s.company().token()))
                        .param("direction", "outbox"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void pushingTheSameInvoiceNoUpdatesIt() throws Exception {
        Seeded s = seeded();
        pushInvoices(s.erpToken(), List.of(invoice("INV-002", "2026-12-10", 400000, "KHR", "Paid")))
                .andExpect(jsonPath("$.data.created").value(0))
                .andExpect(jsonPath("$.data.updated").value(1));

        JsonNode data = list(s.company().token(), "start_date", "2026-11-01", "end_date", "2026-12-31",
                "search_value", "INV-002");
        assertThat(data.path("invoices")).hasSize(1);
        assertThat(data.path("invoices").get(0).path("status").asText()).isEqualTo("PAID");
    }

    @Test
    void onlyTheThreeStatusesAreAccepted() throws Exception {
        Company company = registerCompany();
        String erp = erpToken(generateApiKey(company));
        // "In Progress" as shown in the UI is accepted too
        pushInvoices(erp, List.of(invoice("ST-1", "2026-12-10", 1, "USD", "In Progress")))
                .andExpect(status().isOk());
        JsonNode data = list(company.token(), "start_date", "2026-12-01", "end_date", "2026-12-31");
        assertThat(data.path("invoices").get(0).path("status").asText()).isEqualTo("IN_PROCESS");

        pushInvoices(erp, List.of(invoice("ST-2", "2026-12-10", 1, "USD", "ACCEPTED")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status.message").value(org.hamcrest.Matchers.containsString("IN_PROCESS, VALID or PAID")));
    }

    @Test
    void filtersSearchSortAndPaging() throws Exception {
        Seeded s = seeded();
        String token = s.company().token();

        // yyyyMMdd dates (the date picker's format) and sorting by amount
        assertThat(invoiceNos(list(token, "start_date", "20261101", "end_date", "20261231",
                "sort_columns", "grandTotal:asc"))).containsExactly("INV-003", "INV-001", "INV-002");

        assertThat(invoiceNos(list(token, "start_date", "2026-11-01", "end_date", "2026-12-31",
                "search_value", "vanna", "erp_system", String.valueOf(s.company().erpId()))))
                .containsExactly("INV-002");

        // The search box also matches the Product ID (ERP system name) and the E-Invoice ID, any case
        assertThat(invoiceNos(list(token, "start_date", "2026-11-01", "end_date", "2026-12-31",
                "search_value", s.company().systemName().toLowerCase())))
                .containsExactly("INV-002", "INV-001", "INV-003");
        assertThat(invoiceNos(list(token, "start_date", "2026-11-01", "end_date", "2026-12-31",
                "search_value", "ei-aaa"))).containsExactly("INV-001");

        JsonNode page = list(token, "start_date", "2026-11-01", "end_date", "2026-12-31",
                "page_size", "2", "page_number", "1");
        assertThat(invoiceNos(page)).containsExactly("INV-003");
        assertThat(page.path("pagination").path("current_page").asInt()).isEqualTo(1);
        assertThat(page.path("pagination").path("total_pages").asInt()).isEqualTo(2);
        assertThat(page.path("pagination").path("last").asBoolean()).isTrue();

        // Sorting by the ERP system name works through the join
        list(adminToken(), "start_date", "2026-11-01", "end_date", "2026-12-31", "sort_columns", "erpSystem:asc");
    }

    @Test
    void companiesSeeOnlyTheirOwnInvoicesAndAdminSeesAll() throws Exception {
        Seeded s = seeded();
        Company other = registerCompany();

        assertThat(list(other.token(), "start_date", "2026-11-01", "end_date", "2026-12-31")
                .path("invoices")).isEmpty();
        assertThat(invoiceNos(list(adminToken(), "start_date", "2026-11-01", "end_date", "2026-12-31",
                "erp_system", String.valueOf(s.company().erpId())))).hasSize(3);
    }

    @Test
    void badListParametersAre400() throws Exception {
        String admin = adminToken();
        mvc.perform(get("/api/bo/v1/invoices").header("Authorization", bearer(admin)).param("start_date", "yesterday"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status.message").value("start_date must be a date in yyyy-MM-dd format"));
        mvc.perform(get("/api/bo/v1/invoices").header("Authorization", bearer(admin))
                        .param("start_date", "2026-12-31").param("end_date", "2026-12-01"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/bo/v1/invoices").header("Authorization", bearer(admin)).param("sort_columns", "drop:asc"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void invalidInvoicesAreRejected() throws Exception {
        Seeded s = seeded();
        pushInvoices(s.erpToken(), List.of(invoice("X-1", "2026-12-10", -1, "USD", "PAID")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status.message").value("amount must not be negative"));
        pushInvoices(s.erpToken(), List.of(invoice("X-2", "2026-12-10", 1, "usd", "PAID")))
                .andExpect(status().isBadRequest());
        pushInvoices(s.erpToken(), List.of(invoice("X-3", "2026-12-10", 1, "USD", "PAID"),
                        invoice("X-3", "2026-12-11", 2, "USD", "PAID")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status.message").value("invoice_no X-3 appears more than once in this request"));
        pushInvoices(s.erpToken(), List.of())
                .andExpect(status().isBadRequest());
    }

    @Test
    void tokensStayOnTheirSideOfTheApi() throws Exception {
        Seeded s = seeded();
        // ERP token on the web UI API
        mvc.perform(get("/api/bo/v1/invoices").header("Authorization", bearer(s.erpToken())))
                .andExpect(status().isForbidden());
        // Web UI token on the ERP API
        pushInvoices(s.company().token(), List.of(invoice("Y-1", "2026-12-10", 1, "USD", "PAID")))
                .andExpect(status().isForbidden());
        // Wrong client secret
        mvc.perform(post("/openapi/api/erp/v1/auth/token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("client_id", "erp_missing", "client_secret", "nope"))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void deletingTheErpSystemStopsItsToken() throws Exception {
        Seeded s = seeded();
        mvc.perform(delete("/api/bo/v1/erp-system/{id}", s.company().erpId())
                        .header("Authorization", bearer(adminToken())))
                .andExpect(status().isOk());
        pushInvoices(s.erpToken(), List.of(invoice("Z-1", "2026-12-10", 1, "USD", "PAID")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status.message").value("ERP system is no longer active"));
    }
}
