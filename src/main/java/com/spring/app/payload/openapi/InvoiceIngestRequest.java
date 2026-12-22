package com.spring.app.payload.openapi;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

public record InvoiceIngestRequest(
        @NotEmpty(message = "invoices must contain at least one invoice")
        @Size(max = 500, message = "Send at most 500 invoices per request")
        List<@Valid InvoiceIngestItem> invoices
) {
}
