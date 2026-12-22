package com.spring.app.domain.invoice;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

/** One row of an invoice's item table (the tax invoice PDF). */
@Entity
@Table(name = "invoice_lines", indexes = @Index(name = "idx_invoice_line_invoice", columnList = "invoice_id"))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@ToString(exclude = "invoice")
public class InvoiceLine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "invoice_line_id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "invoice_id", nullable = false)
    private Invoice invoice;

    @Column(name = "line_no", nullable = false)
    private int lineNo;

    /** First line is the item; following lines are details. A line starting with "- " is a bullet. */
    @Column(name = "description", nullable = false, length = 2000)
    private String description;

    @Column(name = "quantity", nullable = false, precision = 19, scale = 4)
    private BigDecimal quantity;

    @Column(name = "unit_price", nullable = false, precision = 19, scale = 4)
    private BigDecimal unitPrice;

    @Column(name = "discount", precision = 19, scale = 2)
    private BigDecimal discount;

    @Column(name = "amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;
}
