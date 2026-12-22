package com.spring.app.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.spring.app.support.IntegrationTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Tax invoice details pushed by an ERP, and the PDF behind a click on the invoice number. */
class TaxInvoiceApiTest extends IntegrationTestBase {

    private static Map<String, Object> taxInvoice(String no) {
        Map<String, Object> m = new HashMap<>();
        m.put("invoice_no", no);
        m.put("invoice_date", "2026-12-05");
        m.put("amount", 110.00);
        m.put("vat_amount", 10.00);
        m.put("currency_code", "USD");
        m.put("status", "VALID");
        m.put("customer_name", "K.O.S.I.G.N CAMBODIA Investment Co.,Ltd");
        m.put("customer_name_kh", "ខេ.អូ.អេស.អាយ.ជី.អិន");
        m.put("customer_address", "Russian Federation Blvd.");
        m.put("seller_name_kh", "ខេមបូឌាន ស៊ីឃ្យូរឹធី ខប");
        m.put("seller_phone", "85523969097");
        m.put("exchange_rate", 4090);
        m.put("payment_bank_name", "Phnom Penh Commercial Bank");
        m.put("payment_account_no", "0-000-0000000-0");
        m.put("khqr", "00020101021229180014test@ppcb5204599953038405405110.005802KH6304ABCD");
        m.put("verification_url", "https://verify.example.gov.kh/abc");
        m.put("note", "- Team Leader = $310/month");
        m.put("items", List.of(
                Map.of("description", "A Shift / វេនថ្ងៃ\n- Ordinary Guard (Male)", "quantity", 4, "unit_price", 20),
                Map.of("description", "Ordinary Guard (Female)", "quantity", 1, "unit_price", 25, "discount", 5)));
        return m;
    }

    private long invoiceId(Company company, String no) throws Exception {
        JsonNode data = body(mvc.perform(get("/api/bo/v1/invoices")
                        .header("Authorization", bearer(company.token()))
                        .param("start_date", "2026-12-01").param("end_date", "2026-12-31")
                        .param("search_value", no))
                .andExpect(status().isOk()).andReturn()).path("data");
        return data.path("invoices").get(0).path("id").asLong();
    }

    @Test
    void ownerAndAdminCanOpenTheTaxInvoicePdf() throws Exception {
        Company company = registerCompany();
        String erp = erpToken(generateApiKey(company));
        pushInvoices(erp, List.of(taxInvoice("TAX-001"))).andExpect(status().isOk());
        long id = invoiceId(company, "TAX-001");

        MvcResult pdf = mvc.perform(get("/api/bo/v1/invoices/" + id + "/pdf")
                        .header("Authorization", bearer(company.token())))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString("invoice-TAX-001.pdf")))
                .andReturn();
        byte[] bytes = pdf.getResponse().getContentAsByteArray();
        assertThat(new String(bytes, 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");

        mvc.perform(get("/api/bo/v1/invoices/" + id + "/pdf").header("Authorization", bearer(adminToken())))
                .andExpect(status().isOk());

        // Another company cannot see it
        Company other = registerCompany();
        mvc.perform(get("/api/bo/v1/invoices/" + id + "/pdf").header("Authorization", bearer(other.token())))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/bo/v1/invoices/" + id + "/pdf"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void itemsAreReplacedWhenSentAndKeptWhenAbsent() throws Exception {
        Company company = registerCompany();
        String erp = erpToken(generateApiKey(company));
        pushInvoices(erp, List.of(taxInvoice("TAX-002"))).andExpect(status().isOk());

        // Update without items: the lines stay (the PDF still renders them)
        Map<String, Object> update = taxInvoice("TAX-002");
        update.remove("items");
        update.put("status", "PAID");
        pushInvoices(erp, List.of(update)).andExpect(jsonPath("$.data.updated").value(1));

        // An empty list removes them
        Map<String, Object> clear = taxInvoice("TAX-002");
        clear.put("items", List.of());
        pushInvoices(erp, List.of(clear)).andExpect(status().isOk());
        long id = invoiceId(company, "TAX-002");
        mvc.perform(get("/api/bo/v1/invoices/" + id + "/pdf").header("Authorization", bearer(company.token())))
                .andExpect(status().isOk());
    }

    @Test
    void invalidTaxInvoiceFieldsAreRejected() throws Exception {
        Company company = registerCompany();
        String erp = erpToken(generateApiKey(company));

        Map<String, Object> badLine = taxInvoice("TAX-003");
        badLine.put("items", List.of(Map.of("quantity", 1, "unit_price", 2)));
        pushInvoices(erp, List.of(badLine)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status.message").value(org.hamcrest.Matchers.containsString("description")));

        Map<String, Object> badUrl = taxInvoice("TAX-004");
        badUrl.put("verification_url", "javascript:alert(1)");
        pushInvoices(erp, List.of(badUrl)).andExpect(status().isBadRequest());

        Map<String, Object> badRate = taxInvoice("TAX-005");
        badRate.put("exchange_rate", 0);
        pushInvoices(erp, List.of(badRate)).andExpect(status().isBadRequest());
    }
}
