package com.spring.app.payload.invoice;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** types/invoices.ts Invoices. product_id is the ERP system name (the "Product ID" filter). */
public record InvoiceResponse(
        Long id,
        LocalDate date,
        String productId,
        String customerName,
        String customerTaxId,
        String sellerName,
        String sellerTaxId,
        String invoiceNo,
        String einvoiceId,
        BigDecimal amount,
        String status,
        String currencyCode,
        BigDecimal vatAmount,
        LocalDateTime issueDateTime,
        LocalDateTime dueDateTime,
        String note
) {
}
