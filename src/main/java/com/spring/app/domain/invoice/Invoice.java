package com.spring.app.domain.invoice;

import com.spring.app.domain.BaseEntity;
import com.spring.app.domain.erp.ErpSystem;
import com.spring.app.enums.InvoiceStatus;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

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
@ToString(exclude = "erpSystem")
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

    @Column(name = "note", length = 500)
    private String note;
}
