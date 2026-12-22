package com.spring.app.payload.invoice;

import com.spring.app.common.Pagination;

import java.util.List;

public record InvoiceListResponse(Pagination pagination, List<InvoiceResponse> invoices) {
}
