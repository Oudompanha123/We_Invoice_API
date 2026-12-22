package com.spring.app.domain.client;

import com.spring.app.domain.user.User;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

/** Single-use code from the sign-in popup, exchanged by the client at /auth/connect. Stored hashed. */
@Entity
@Table(name = "client_authorization_codes")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@ToString(exclude = {"apiClient", "user"})
public class AuthorizationCode {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "code_id")
    private Long id;

    /** SHA-256 of the code, hex */
    @Column(name = "code_hash", nullable = false, unique = true, length = 64)
    private String codeHash;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "api_client_id", nullable = false)
    private ApiClient apiClient;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(name = "redirect_url", nullable = false, length = 500)
    private String redirectUrl;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "used_at")
    private Instant usedAt;
}
