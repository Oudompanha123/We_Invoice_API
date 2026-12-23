package com.spring.app.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

/**
 * Webhook calls to ERP systems (app.webhook).
 *
 * @param enabled              run the background sender (tests turn it off and call it directly)
 * @param pollIntervalMs       how often due deliveries are picked up
 * @param retryDelaysSeconds   wait before each retry; the delivery fails after the last one
 * @param allowPrivateNetworks allow URLs that resolve to localhost / private / link-local addresses
 *                             (dev only: in production they would let a webhook URL reach internal services)
 * @param requireHttps         refuse plain http webhook URLs
 */
@ConfigurationProperties(prefix = "app.webhook")
public record WebhookProperties(Boolean enabled,
                                Long pollIntervalMs,
                                List<Long> retryDelaysSeconds,
                                Boolean allowPrivateNetworks,
                                Boolean requireHttps,
                                Integer connectTimeoutSeconds,
                                Integer requestTimeoutSeconds) {

    public WebhookProperties {
        enabled = enabled == null || enabled;
        pollIntervalMs = pollIntervalMs == null ? 10_000L : pollIntervalMs;
        // 1 min, 5 min, 30 min, 2 h, 6 h, 12 h: about 21 hours in all
        retryDelaysSeconds = retryDelaysSeconds == null || retryDelaysSeconds.isEmpty()
                ? List.of(60L, 300L, 1_800L, 7_200L, 21_600L, 43_200L) : retryDelaysSeconds;
        allowPrivateNetworks = allowPrivateNetworks != null && allowPrivateNetworks;
        requireHttps = requireHttps != null && requireHttps;
        connectTimeoutSeconds = connectTimeoutSeconds == null ? 5 : connectTimeoutSeconds;
        requestTimeoutSeconds = requestTimeoutSeconds == null ? 10 : requestTimeoutSeconds;
    }

    /** First try plus one per retry delay */
    public int maxAttempts() {
        return retryDelaysSeconds.size() + 1;
    }
}
