package com.spring.app.payload.client;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * An invoice as the /connect client sees it. camelCase, unlike the rest of the API,
 * because that is what the client reads (documentId, documentNumber, documentDate, amount).
 * documentId is what /documents/download/{documentId} takes.
 */
@JsonNaming(PropertyNamingStrategies.LowerCamelCaseStrategy.class)
public record DocumentItem(
        String documentId,
        String documentNumber,
        LocalDate documentDate,
        BigDecimal amount,
        BigDecimal vatAmount,
        String currencyCode,
        String status,
        String einvoiceId,
        String customerName,
        String customerTaxId,
        String sellerName,
        String sellerTaxId
) {
}
