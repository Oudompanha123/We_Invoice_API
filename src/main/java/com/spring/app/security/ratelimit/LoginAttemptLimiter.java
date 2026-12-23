package com.spring.app.security.ratelimit;

import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Counts failed sign-ins per account (user ID or client_id) and per client IP, and refuses
 * further attempts with 429 once either reaches its limit, until that window ends.
 *
 * <p>Usage: {@code check} before verifying the password, then {@code failed} or {@code succeeded}.
 * The account counter does not care whether the account exists, so a block reveals nothing.
 *
 * <p>Counters live in memory: they reset on restart and are per instance. Run one instance, or
 * move this to a shared store (Redis) before scaling out.
 */
@Component
@Slf4j
public class LoginAttemptLimiter {

    /** Accounts sharing a scope share counters: the web login and the /connect popup are the same accounts. */
    public enum Scope { USER, ERP_CLIENT, API_CLIENT, PASSWORD_CHANGE }

    /** Sent by the Next.js server: the browser's address, believed only with the right proxy secret. */
    public static final String CLIENT_IP_HEADER = "X-WeInvoice-Client-IP";
    public static final String PROXY_SECRET_HEADER = "X-WeInvoice-Proxy-Secret";
    private static final java.util.regex.Pattern IP = java.util.regex.Pattern.compile("^[0-9A-Fa-f:.]{2,45}$");

    private static final int CLEANUP_THRESHOLD = 10_000;
    private static final int MAX_ENTRIES = 200_000;

    private final LoginLimitProperties props;
    private final Clock clock;
    private final Map<String, Window> windows = new ConcurrentHashMap<>();

    @Autowired
    public LoginAttemptLimiter(LoginLimitProperties props) {
        this(props, Clock.systemUTC());
    }

    LoginAttemptLimiter(LoginLimitProperties props, Clock clock) {
        this.props = props;
        this.clock = clock;
    }

    /** Throws TooManyAttemptsException when the account or the caller's IP is blocked. */
    public void check(Scope scope, String account) {
        check(scope, account, currentClientIp());
    }

    public void failed(Scope scope, String account) {
        failed(scope, account, currentClientIp());
    }

    /** A correct password clears the account's failures (not the IP's). */
    public void succeeded(Scope scope, String account) {
        windows.remove(accountKey(scope, account));
    }

    void check(Scope scope, String account, String ip) {
        Instant now = clock.instant();
        long wait = Math.max(
                blockedFor(accountKey(scope, account), props.accountMaxFailures(), now),
                ip == null ? 0 : blockedFor(ipKey(scope, ip), props.ipMaxFailures(), now));
        if (wait > 0) {
            log.warn("Sign-in refused (rate limit) scope={} account={} ip={}", scope, account, ip);
            throw new TooManyAttemptsException(wait);
        }
    }

    void failed(Scope scope, String account, String ip) {
        Instant now = clock.instant();
        if (windows.size() > CLEANUP_THRESHOLD) {
            windows.entrySet().removeIf(e -> e.getValue().expired(now, props.window()));
        }
        if (windows.size() >= MAX_ENTRIES) {
            // Many distinct keys at once (spraying random user IDs): keep counting per IP only
            log.warn("Login limiter is full ({} keys); counting by IP only", windows.size());
        } else {
            increment(accountKey(scope, account), now);
        }
        if (ip != null) {
            increment(ipKey(scope, ip), now);
        }
    }

    private void increment(String key, Instant now) {
        windows.compute(key, (k, w) -> w == null || w.expired(now, props.window()) ? new Window(now, 1) : w.plusOne());
    }

    /** Seconds until the key may try again, or 0. */
    private long blockedFor(String key, int max, Instant now) {
        Window w = windows.get(key);
        if (w == null || w.failures() < max) {
            return 0;
        }
        Instant end = w.start().plus(props.window());
        if (!now.isBefore(end)) {
            windows.remove(key, w);
            return 0;
        }
        return Math.max(1, Duration.between(now, end).toSeconds());
    }

    private static String accountKey(Scope scope, String account) {
        return scope + ":a:" + (account == null ? "" : account.trim().toLowerCase(Locale.ROOT));
    }

    private static String ipKey(Scope scope, String ip) {
        return scope + ":ip:" + ip;
    }

    /**
     * The caller's IP: X-WeInvoice-Client-IP when the request carries the Next.js server's proxy secret
     * (app.security.login-limit.proxy-secret); else X-Forwarded-For's last entry, the address a trusted proxy
     * (app.security.login-limit.trusted-proxies) saw; else the connection's address.
     */
    String currentClientIp() {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs)) {
            return null;
        }
        HttpServletRequest request = attrs.getRequest();
        if (props.proxySecret() != null) {
            String given = request.getHeader(PROXY_SECRET_HEADER);
            String clientIp = request.getHeader(CLIENT_IP_HEADER);
            if (given != null && clientIp != null && MessageDigest.isEqual(
                    given.getBytes(StandardCharsets.UTF_8), props.proxySecret().getBytes(StandardCharsets.UTF_8))) {
                String ip = clientIp.trim();
                if (IP.matcher(ip).matches()) {
                    return ip;
                }
            }
        }
        String remote = request.getRemoteAddr();
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank() && props.trustedProxies().contains(remote)) {
            String[] parts = forwarded.split(",");
            String last = parts[parts.length - 1].trim();
            if (!last.isEmpty()) {
                return last;
            }
        }
        return remote;
    }

    private record Window(Instant start, int failures) {
        Window plusOne() {
            return new Window(start, failures + 1);
        }

        boolean expired(Instant now, Duration window) {
            return !now.isBefore(start.plus(window));
        }
    }
}
