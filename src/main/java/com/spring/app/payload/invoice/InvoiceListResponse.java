package com.spring.app.payload.invoice;

import com.spring.app.common.Pagination;

import java.util.List;

/** counts: the All / Inbox / Sent tab totals for the same filters (date, ERP system, search). */
public record InvoiceListResponse(Pagination pagination, List<InvoiceResponse> invoices, Counts counts) {

    public record Counts(long all, long inbox, long sent) {
    }
}
