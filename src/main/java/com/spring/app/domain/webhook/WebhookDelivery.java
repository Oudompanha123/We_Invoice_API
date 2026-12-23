package com.spring.app.domain.webhook;

import com.spring.app.domain.BaseEntity;
import com.spring.app.domain.erp.ErpSystem;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

/**
 * One webhook event for one ERP system (outbox): written in the same transaction as the change,
 * then sent and retried by WebhookDispatcher.
 */
@Entity
@Table(name = "webhook_deliveries", indexes = {
        @Index(name = "idx_webhook_due", columnList = "status, next_attempt_at"),
        @Index(name = "idx_webhook_erp", columnList = "erp_system_id, created_at")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@ToString(exclude = {"erpSystem", "payload"})
public class WebhookDelivery extends BaseEntity {

    public enum State { PENDING, DELIVERED, FAILED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "webhook_delivery_id")
    private Long id;

    /** The receiving ERP system */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "erp_system_id", nullable = false)
    private ErpSystem erpSystem;

    /** evt_... sent as X-WeInvoice-Event-Id; the same on every retry so the ERP can ignore repeats */
    @Column(name = "event_id", nullable = false, unique = true, length = 40)
    private String eventId;

    @Column(name = "event_type", nullable = false, length = 50)
    private String eventType;

    /** The exact JSON body sent (and signed) on every attempt */
    @Column(name = "payload", nullable = false, columnDefinition = "text")
    private String payload;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    @Builder.Default
    private State status = State.PENDING;

    @Column(name = "attempts", nullable = false)
    @Builder.Default
    private int attempts = 0;

    @Column(name = "next_attempt_at")
    private Instant nextAttemptAt;

    @Column(name = "last_attempt_at")
    private Instant lastAttemptAt;

    @Column(name = "last_status_code")
    private Integer lastStatusCode;

    @Column(name = "last_error", length = 500)
    private String lastError;

    @Column(name = "delivered_at")
    private Instant deliveredAt;
}
