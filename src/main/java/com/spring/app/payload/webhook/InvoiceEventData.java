package com.spring.app.payload.webhook;

import com.spring.app.domain.erp.ErpSystem;
import com.spring.app.domain.invoice.Invoice;
import com.spring.app.domain.invoice.InvoiceLine;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * data of invoice.received / invoice.updated: who sent the invoice and the invoice itself.
 * previous_status is set on invoice.updated only.
 */
public record InvoiceEventData(Sender sender, InvoiceData invoice, String previousStatus) {

    public record Sender(String companyName, String taxId, String erpSystem) {
    }

    public record InvoiceData(String invoiceNo, LocalDate invoiceDate, String einvoiceId, String status,
                              String currencyCode, BigDecimal amount, BigDecimal vatAmount,
                              BigDecimal exchangeRate, BigDecimal vatRate,
                              String sellerName, String sellerNameKh, String sellerTaxId,
                              String sellerAddress, String sellerAddressKh, String sellerPhone,
                              String customerName, String customerNameKh, String customerTaxId,
                              String customerAddress, String customerAddressKh, String customerPhone,
                              LocalDateTime issueDateTime, LocalDateTime dueDateTime, String note,
                              String paymentBankName, String paymentAccountNo, String paymentAccountName,
                              String khqr, String verificationUrl, List<Item> items) {
    }

    public record Item(int lineNo, String description, BigDecimal quantity, BigDecimal unitPrice,
                       BigDecimal discount, BigDecimal amount) {
    }

    /** khqr: the payment code shown on the invoice (sent by the ERP or generated), may be null */
    public static InvoiceEventData of(ErpSystem sender, Invoice i, String previousStatus, String khqr,
                                      String verificationUrl) {
        List<Item> items = i.getLines().stream().map(InvoiceEventData::item).toList();
        return new InvoiceEventData(
                new Sender(sender.getCompanyName(), sender.getVatTin(), sender.getSystemName()),
                new InvoiceData(i.getInvoiceNo(), i.getInvoiceDate(), i.getEinvoiceId(), i.getStatus().name(),
                        i.getCurrencyCode(), i.getAmount(), i.getVatAmount(), i.getExchangeRate(), i.getVatRate(),
                        i.getSellerName(), i.getSellerNameKh(), i.getSellerTaxId(),
                        i.getSellerAddress(), i.getSellerAddressKh(), i.getSellerPhone(),
                        i.getCustomerName(), i.getCustomerNameKh(), i.getCustomerTaxId(),
                        i.getCustomerAddress(), i.getCustomerAddressKh(), i.getCustomerPhone(),
                        i.getIssueDateTime(), i.getDueDateTime(), i.getNote(),
                        i.getPaymentBankName(), i.getPaymentAccountNo(), i.getPaymentAccountName(),
                        khqr, verificationUrl, items),
                previousStatus);
    }

    private static Item item(InvoiceLine l) {
        return new Item(l.getLineNo(), l.getDescription(), l.getQuantity(), l.getUnitPrice(), l.getDiscount(), l.getAmount());
    }
}
