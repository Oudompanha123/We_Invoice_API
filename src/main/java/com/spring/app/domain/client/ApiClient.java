package com.spring.app.domain.client;

import com.spring.app.domain.BaseEntity;
import com.spring.app.enums.Status;
import jakarta.persistence.*;
import lombok.*;

import java.util.Arrays;
import java.util.List;

/**
 * A third-party application that companies can connect to their We-Invoice account
 * (the /connect flow). Registered from configuration: app.open-api.clients.
 */
@Entity
@Table(name = "api_clients")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ApiClient extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "api_client_id")
    private Long id;

    @Column(name = "client_id", nullable = false, unique = true, length = 64)
    private String clientId;

    @Column(name = "client_secret_hash", nullable = false, length = 100)
    private String clientSecretHash;

    /** Shown to the company on the sign-in page */
    @Column(name = "name", nullable = false, length = 100)
    private String name;

    /** Comma-separated. The authorize redirect must match one exactly. */
    @Column(name = "redirect_urls", nullable = false, length = 1000)
    private String redirectUrls;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    @Builder.Default
    private Status status = Status.ACTIVE;

    public List<String> redirectUrlList() {
        return Arrays.stream(redirectUrls.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
    }

    public boolean allowsRedirect(String url) {
        return url != null && redirectUrlList().contains(url);
    }
}
