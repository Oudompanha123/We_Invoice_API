package com.spring.app.enums;

/** Invoice statuses the web UI shows as badges (components/ui/invoices/columns.tsx). */
public enum InvoiceStatus {
    VALID,
    DELIVERED,
    ACKNOWLEDGED,
    IN_PROCESS,
    UNDER_QUERY,
    CONDITIONALLY_ACCEPTED,
    ACCEPTED,
    REJECTED,
    PAID
}
