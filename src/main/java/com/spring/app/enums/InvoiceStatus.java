package com.spring.app.enums;

import com.fasterxml.jackson.annotation.JsonCreator;

import java.util.Locale;

/**
 * The three invoice statuses (badges in components/ui/invoices/columns.tsx):
 * <ul>
 *   <li>IN_PROCESS: the invoice is currently being processed ("In Progress")</li>
 *   <li>VALID: the invoice has been validated by CamInvoice</li>
 *   <li>PAID: the invoice has been completely paid</li>
 * </ul>
 */
public enum InvoiceStatus {
    IN_PROCESS,
    VALID,
    PAID;

    /** ERPs may send "IN_PROCESS", "in_progress", "In Progress", "valid", "Paid"... */
    @JsonCreator
    public static InvoiceStatus from(String value) {
        if (value == null) return null;
        String key = value.trim().toUpperCase(Locale.ROOT).replace(' ', '_').replace('-', '_');
        if (key.equals("IN_PROGRESS")) return IN_PROCESS;
        for (InvoiceStatus s : values()) {
            if (s.name().equals(key)) return s;
        }
        throw new UnknownStatusException(value);
    }

    /** Reported to the ERP as a 400 with this message (GlobalExceptionHandler). */
    public static class UnknownStatusException extends IllegalArgumentException {
        public UnknownStatusException(String value) {
            super("status '" + (value.length() > 40 ? value.substring(0, 40) + "..." : value)
                    + "' is not supported: use IN_PROCESS, VALID or PAID");
        }
    }
}
