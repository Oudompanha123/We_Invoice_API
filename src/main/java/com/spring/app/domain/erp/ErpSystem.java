package com.spring.app.domain.erp;

import com.spring.app.domain.BaseEntity;
import com.spring.app.domain.user.User;
import com.spring.app.enums.Status;
import jakarta.persistence.*;
import lombok.*;

/**
 * An ERP system registered with We-Invoice. Each belongs to one company login (owner).
 * The ERP pushes invoices through the open API using its client_id / client_secret.
 */
@Entity
@Table(name = "erp_systems", indexes = {
        @Index(name = "idx_erp_owner", columnList = "owner_user_id"),
        @Index(name = "idx_erp_status", columnList = "status")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@ToString(exclude = "owner")
public class ErpSystem extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "erp_system_id")
    private Long id;

    @Column(name = "system_name", nullable = false, length = 100)
    private String systemName;

    @Column(name = "company_name", nullable = false, length = 100)
    private String companyName;

    @Column(name = "vat_tin", nullable = false, length = 50)
    private String vatTin;

    /** ERP callback URL */
    @Column(name = "api_endpoint", length = 255)
    private String apiEndpoint;

    /** Signing secret shared with the ERP, shown in the UI as "signing secret" */
    @Column(name = "api_key", length = 100)
    private String apiKey;

    @Column(name = "client_id", unique = true, length = 64)
    private String clientId;

    /** BCrypt hash: the plain secret is shown once, when generated */
    @Column(name = "client_secret_hash", length = 100)
    private String clientSecretHash;

    /** Masked form for display, e.g. "************a1B2" */
    @Column(name = "client_secret_masked", length = 64)
    private String clientSecretMasked;

    /** KHQR: Bakong account the company is paid to, e.g. "krong@ppcb" (used when the ERP sends no KHQR) */
    @Column(name = "bakong_account_id", length = 32)
    private String bakongAccountId;

    /** KHQR: merchant ID for a Bakong merchant account; empty for an individual account */
    @Column(name = "khqr_merchant_id", length = 32)
    private String khqrMerchantId;

    /** KHQR: acquiring bank name, e.g. "Phnom Penh Commercial Bank" */
    @Column(name = "khqr_acquiring_bank", length = 32)
    private String khqrAcquiringBank;

    /** KHQR: merchant city (default Phnom Penh) */
    @Column(name = "khqr_city", length = 15)
    private String khqrCity;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "owner_user_id", nullable = false)
    private User owner;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    @Builder.Default
    private Status status = Status.ACTIVE;
}
