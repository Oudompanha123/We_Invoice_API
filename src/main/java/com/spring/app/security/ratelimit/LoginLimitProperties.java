package com.spring.app.security.ratelimit;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.List;

/**
 * Limits on failed sign-ins (app.security.login-limit).
 *
 * @param accountMaxFailures failures allowed per user ID / client_id within the window
 * @param ipMaxFailures      failures allowed per client IP within the window
 * @param window             how long failures are remembered; a blocked key is freed when its window ends
 * @param trustedProxies     addresses whose X-Forwarded-For is believed (the Next.js server, a reverse proxy)
 * @param proxySecret        shared with the Next.js server: with it, its X-WeInvoice-Client-IP header is believed
 *                           from any address (a host such as Vercel calls from changing IPs). Empty = off.
 */
@ConfigurationProperties(prefix = "app.security.login-limit")
public record LoginLimitProperties(Integer accountMaxFailures, Integer ipMaxFailures, Duration window,
                                   List<String> trustedProxies, String proxySecret) {

    public LoginLimitProperties {
        accountMaxFailures = accountMaxFailures == null ? 5 : accountMaxFailures;
        ipMaxFailures = ipMaxFailures == null ? 50 : ipMaxFailures;
        window = window == null ? Duration.ofMinutes(15) : window;
        trustedProxies = trustedProxies == null ? List.of("127.0.0.1", "0:0:0:0:0:0:0:1") : trustedProxies;
        proxySecret = proxySecret == null || proxySecret.isBlank() ? null : proxySecret;
    }
}
