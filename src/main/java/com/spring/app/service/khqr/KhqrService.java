package com.spring.app.service.khqr;

import com.spring.app.domain.erp.ErpSystem;
import com.spring.app.domain.invoice.Invoice;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Instant;

/**
 * The KHQR shown on an invoice: the one the ERP sent, otherwise one generated from the seller's
 * Bakong account (sent with the invoice, or set for the ERP system in Settings) for the grand total.
 */
@Service
public class KhqrService {

    /** null when there is nothing to pay to (no KHQR and no Bakong account) or the currency is not USD/KHR. */
    public String payloadFor(Invoice invoice) {
        if (StringUtils.hasText(invoice.getKhqr())) {
            return invoice.getKhqr();
        }
        ErpSystem erp = invoice.getErpSystem();
        String account = StringUtils.hasText(invoice.getBakongAccountId()) ? invoice.getBakongAccountId()
                : erp == null ? null : erp.getBakongAccountId();
        String currency = invoice.getCurrencyCode();
        if (!StringUtils.hasText(account) || !("USD".equals(currency) || "KHR".equals(currency))) {
            return null;
        }
        // The creation time keeps the code the same every time this invoice is rendered
        Instant created = invoice.getCreatedAt() != null ? invoice.getCreatedAt() : Instant.now();
        return KhqrGenerator.generate(new KhqrGenerator.Request(
                account.trim(),
                erp == null ? null : erp.getKhqrMerchantId(),
                erp == null || !StringUtils.hasText(erp.getKhqrAcquiringBank())
                        ? invoice.getPaymentBankName() : erp.getKhqrAcquiringBank(),
                StringUtils.hasText(invoice.getSellerName()) ? invoice.getSellerName()
                        : erp == null ? null : erp.getCompanyName(),
                erp == null ? null : erp.getKhqrCity(),
                currency,
                invoice.getAmount(),
                invoice.getInvoiceNo(),
                null,
                created.toEpochMilli()));
    }
}
