package com.spring.app.domain.invoice;

import com.spring.app.domain.BaseEntity;
import com.spring.app.domain.erp.ErpSystem;
import com.spring.app.enums.InvoiceStatus;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** An invoice pushed by an ERP system. invoice_no is unique per ERP system. */
@Entity
@Table(name = "invoices",
        uniqueConstraints = @UniqueConstraint(name = "uk_invoice_erp_no", columnNames = {"erp_system_id", "invoice_no"}),
        indexes = {
                @Index(name = "idx_invoice_date", columnList = "invoice_date"),
                @Index(name = "idx_invoice_erp_date", columnList = "erp_system_id, invoice_date")
        })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@ToString(exclude = {"erpSystem", "lines"})
public class Invoice extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "invoice_id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "erp_system_id", nullable = false)
    private ErpSystem erpSystem;

    @Column(name = "invoice_date", nullable = false)
    private LocalDate invoiceDate;

    @Column(name = "invoice_no", nullable = false, length = 50)
    private String invoiceNo;

    @Column(name = "einvoice_id", length = 100)
    private String einvoiceId;

    @Column(name = "customer_name", length = 200)
    private String customerName;

    @Column(name = "customer_tax_id", length = 50)
    private String customerTaxId;

    @Column(name = "seller_name", length = 200)
    private String sellerName;

    @Column(name = "seller_tax_id", length = 50)
    private String sellerTaxId;

    @Column(name = "amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(name = "vat_amount", precision = 19, scale = 2)
    private BigDecimal vatAmount;

    @Column(name = "currency_code", nullable = false, length = 3)
    private String currencyCode;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private InvoiceStatus status;

    @Column(name = "issue_date_time")
    private LocalDateTime issueDateTime;

    @Column(name = "due_date_time")
    private LocalDateTime dueDateTime;

    /** Lines starting with "- " are shown as bullets on the tax invoice. */
    @Column(name = "note", length = 2000)
    private String note;

    // ---- Tax invoice details (all optional; sent by the ERP) ----

    @Column(name = "seller_name_kh", length = 200)
    private String sellerNameKh;

    @Column(name = "seller_address", length = 500)
    private String sellerAddress;

    @Column(name = "seller_address_kh", length = 500)
    private String sellerAddressKh;

    @Column(name = "seller_phone", length = 100)
    private String sellerPhone;

    @Column(name = "customer_name_kh", length = 200)
    private String customerNameKh;

    @Column(name = "customer_address", length = 500)
    private String customerAddress;

    @Column(name = "customer_address_kh", length = 500)
    private String customerAddressKh;

    /** "Telephone No., Representative" */
    @Column(name = "customer_phone", length = 200)
    private String customerPhone;

    /** Riel per 1 US dollar, for the Grand Total (KHR) row of a USD invoice */
    @Column(name = "exchange_rate", precision = 19, scale = 4)
    private BigDecimal exchangeRate;

    /** VAT percentage shown on the invoice (e.g. 10). Derived from the amounts when absent. */
    @Column(name = "vat_rate", precision = 5, scale = 2)
    private BigDecimal vatRate;

    @Column(name = "payment_bank_name", length = 200)
    private String paymentBankName;

    @Column(name = "payment_account_no", length = 100)
    private String paymentAccountNo;

    @Column(name = "payment_account_name", length = 200)
    private String paymentAccountName;

    /** KHQR (EMV) payment string, drawn as the KHQR card */
    /** Bakong account for a generated KHQR when the ERP sends none (overrides the ERP system's) */
    @Column(name = "bakong_account_id", length = 32)
    private String bakongAccountId;

    @Column(name = "khqr", length = 1000)
    private String khqr;

    /** CamInv verification link, drawn as the verification QR code */
    @Column(name = "verification_url", length = 500)
    private String verificationUrl;

    @OneToMany(mappedBy = "invoice", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("lineNo ASC")
    @Builder.Default
    private List<InvoiceLine> lines = new ArrayList<>();

    /** Replaces the item lines, numbering them from 1. */
    public void replaceLines(List<InvoiceLine> newLines) {
        lines.clear();
        int no = 1;
        for (InvoiceLine line : newLines) {
            line.setInvoice(this);
            line.setLineNo(no++);
            lines.add(line);
        }
    }
}
