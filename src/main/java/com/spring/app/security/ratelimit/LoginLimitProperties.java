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
 */
@ConfigurationProperties(prefix = "app.security.login-limit")
public record LoginLimitProperties(Integer accountMaxFailures, Integer ipMaxFailures, Duration window,
                                   List<String> trustedProxies) {

    public LoginLimitProperties {
        accountMaxFailures = accountMaxFailures == null ? 5 : accountMaxFailures;
        ipMaxFailures = ipMaxFailures == null ? 50 : ipMaxFailures;
        window = window == null ? Duration.ofMinutes(15) : window;
        trustedProxies = trustedProxies == null ? List.of("127.0.0.1", "0:0:0:0:0:0:0:1") : trustedProxies;
    }
}
