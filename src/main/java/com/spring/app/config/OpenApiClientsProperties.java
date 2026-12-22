package com.spring.app.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

/**
 * Third-party client apps for the /connect flow (app.open-api.clients).
 * DataInitializer creates or updates them at startup, so this list is the source of truth.
 */
@ConfigurationProperties(prefix = "app.open-api")
public record OpenApiClientsProperties(List<Client> clients) {

    public OpenApiClientsProperties {
        clients = clients == null ? List.of() : clients;
    }

    /**
     * @param redirectUrls comma-separated; the authorize redirect must match one exactly
     */
    public record Client(String clientId, String clientSecret, String name, String redirectUrls) {
    }
}
