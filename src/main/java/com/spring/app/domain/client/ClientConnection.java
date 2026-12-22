package com.spring.app.domain.client;

import com.spring.app.domain.BaseEntity;
import com.spring.app.domain.user.User;
import com.spring.app.enums.Status;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

/**
 * A company login connected to a client app. The client refers to it by member_id
 * (sent as X-Member-Id), never by the user's own id.
 */
@Entity
@Table(name = "client_connections",
        uniqueConstraints = @UniqueConstraint(name = "uk_connection_client_user", columnNames = {"api_client_id", "user_id"}))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@ToString(exclude = {"apiClient", "user"})
public class ClientConnection extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "connection_id")
    private Long id;

    @Column(name = "member_id", nullable = false, unique = true, length = 64)
    private String memberId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "api_client_id", nullable = false)
    private ApiClient apiClient;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    /** ACTIVE while connected, INACTIVE after revoke */
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private Status status;

    @Column(name = "connected_at", nullable = false)
    private Instant connectedAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;
}
