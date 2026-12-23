package com.spring.app.payload.openapi;

import com.spring.app.enums.InvoiceStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * One invoice pushed by an ERP. Sending the same invoice_no again updates it.
 * seller_name / seller_tax_id default to the ERP system's company name and VAT TIN.
 * The fields after note fill the tax invoice PDF and are optional. items replaces the item lines
 * when present and leaves them unchanged when absent; an empty list removes them.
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

        @Size(max = 2000, message = "note must not exceed 2000 characters")
        String note,

        @Size(max = 200, message = "seller_name_kh must not exceed 200 characters") String sellerNameKh,
        @Size(max = 500, message = "seller_address must not exceed 500 characters") String sellerAddress,
        @Size(max = 500, message = "seller_address_kh must not exceed 500 characters") String sellerAddressKh,
        @Size(max = 100, message = "seller_phone must not exceed 100 characters") String sellerPhone,
        @Size(max = 200, message = "customer_name_kh must not exceed 200 characters") String customerNameKh,
        @Size(max = 500, message = "customer_address must not exceed 500 characters") String customerAddress,
        @Size(max = 500, message = "customer_address_kh must not exceed 500 characters") String customerAddressKh,
        @Size(max = 200, message = "customer_phone must not exceed 200 characters") String customerPhone,

        @Positive(message = "exchange_rate must be positive")
        @Digits(integer = 15, fraction = 4, message = "exchange_rate allows at most 4 decimal places")
        BigDecimal exchangeRate,

        @DecimalMin(value = "0", message = "vat_rate must not be negative")
        @DecimalMax(value = "100", message = "vat_rate must not exceed 100")
        @Digits(integer = 3, fraction = 2, message = "vat_rate allows at most 2 decimal places")
        BigDecimal vatRate,

        @Size(max = 200, message = "payment_bank_name must not exceed 200 characters") String paymentBankName,
        @Size(max = 100, message = "payment_account_no must not exceed 100 characters") String paymentAccountNo,
        @Size(max = 200, message = "payment_account_name must not exceed 200 characters") String paymentAccountName,
        @Size(max = 1000, message = "khqr must not exceed 1000 characters") String khqr,

        /** With no khqr, a KHQR is generated for this Bakong account (else the ERP system's) */
        @Size(max = 32, message = "bakong_account_id must not exceed 32 characters")
        @Pattern(regexp = "^[A-Za-z0-9._-]{1,30}@[A-Za-z0-9._-]{1,30}$", message = "bakong_account_id must look like name@bank")
        String bakongAccountId,

        @Size(max = 500, message = "verification_url must not exceed 500 characters")
        @Pattern(regexp = "^https?://\\S+$", message = "verification_url must be an http(s) URL")
        String verificationUrl,

        @Valid @Size(max = 200, message = "items allows at most 200 lines")
        List<InvoiceIngestLine> items
) {
}
