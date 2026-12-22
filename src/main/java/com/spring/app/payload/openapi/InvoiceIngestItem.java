package com.spring.app.payload.openapi;

import com.spring.app.enums.InvoiceStatus;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * One invoice pushed by an ERP. Sending the same invoice_no again updates it.
 * seller_name / seller_tax_id default to the ERP system's company name and VAT TIN.
 */
public record InvoiceIngestItem(
        @NotBlank(message = "invoice_no is required") @Size(max = 50, message = "invoice_no must not exceed 50 characters")
        String invoiceNo,

        @Size(max = 100, message = "einvoice_id must not exceed 100 characters")
        String einvoiceId,

        @NotNull(message = "invoice_date is required")
        LocalDate invoiceDate,

        @Size(max = 200, message = "customer_name must not exceed 200 characters")
        String customerName,

        @Size(max = 50, message = "customer_tax_id must not exceed 50 characters")
        String customerTaxId,

        @Size(max = 200, message = "seller_name must not exceed 200 characters")
        String sellerName,

        @Size(max = 50, message = "seller_tax_id must not exceed 50 characters")
        String sellerTaxId,

        @NotNull(message = "amount is required") @PositiveOrZero(message = "amount must not be negative")
        @Digits(integer = 17, fraction = 2, message = "amount allows at most 2 decimal places")
        BigDecimal amount,

        @PositiveOrZero(message = "vat_amount must not be negative")
        @Digits(integer = 17, fraction = 2, message = "vat_amount allows at most 2 decimal places")
        BigDecimal vatAmount,

        @NotBlank(message = "currency_code is required")
        @Pattern(regexp = "^[A-Z]{3}$", message = "currency_code must be a 3-letter ISO code such as USD or KHR")
        String currencyCode,

        @NotNull(message = "status is required")
        InvoiceStatus status,

        LocalDateTime issueDateTime,
        LocalDateTime dueDateTime,

        @Size(max = 500, message = "note must not exceed 500 characters")
        String note
) {
}
