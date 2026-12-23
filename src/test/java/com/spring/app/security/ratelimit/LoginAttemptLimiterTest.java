package com.spring.app.security.ratelimit;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static com.spring.app.security.ratelimit.LoginAttemptLimiter.Scope.ERP_CLIENT;
import static com.spring.app.security.ratelimit.LoginAttemptLimiter.Scope.USER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LoginAttemptLimiterTest {

    private static class MutableClock extends Clock {
        Instant now = Instant.parse("2026-12-22T00:00:00Z");
        @Override public ZoneOffset getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    private final MutableClock clock = new MutableClock();
    private final LoginLimitProperties props = new LoginLimitProperties(3, 5, Duration.ofMinutes(15), null, null);
    private final LoginAttemptLimiter limiter = new LoginAttemptLimiter(props, clock);

    private void fail(String account, String ip, int times) {
        for (int i = 0; i < times; i++) limiter.failed(USER, account, ip);
    }

    @Test
    void blocksAnAccountAfterTheLimitUntilTheWindowEnds() {
        fail("Alice", "10.0.0.1", 2);
        assertThatCode(() -> limiter.check(USER, "alice", "10.0.0.2")).doesNotThrowAnyException();
        fail("alice", "10.0.0.2", 1);

        // Blocked from any IP, case-insensitively, with the time left
        clock.now = clock.now.plus(Duration.ofMinutes(5));
        assertThatThrownBy(() -> limiter.check(USER, "ALICE", "10.9.9.9"))
                .isInstanceOfSatisfying(TooManyAttemptsException.class, e -> {
                    assertThat(e.getRetryAfterSeconds()).isEqualTo(600);
                    assertThat(e.getMessage()).contains("10 minutes");
                });

        clock.now = clock.now.plus(Duration.ofMinutes(10));
        assertThatCode(() -> limiter.check(USER, "alice", "10.0.0.1")).doesNotThrowAnyException();
    }

    @Test
    void successClearsTheAccountButNotTheIp() {
        fail("bob", "10.0.0.1", 2);
        limiter.succeeded(USER, "bob");
        fail("bob", "10.0.0.1", 2);
        assertThatCode(() -> limiter.check(USER, "bob", "10.0.0.1")).doesNotThrowAnyException();
        // 4 failures from the IP so far; one more reaches the IP limit of 5
        fail("carol", "10.0.0.1", 1);
        assertThatThrownBy(() -> limiter.check(USER, "dave", "10.0.0.1")).isInstanceOf(TooManyAttemptsException.class);
        assertThatCode(() -> limiter.check(USER, "dave", "10.0.0.2")).doesNotThrowAnyException();
    }

    @Test
    void scopesAreSeparate() {
        fail("same-id", "10.0.0.1", 3);
        assertThatThrownBy(() -> limiter.check(USER, "same-id", "10.0.0.3")).isInstanceOf(TooManyAttemptsException.class);
        assertThatCode(() -> limiter.check(ERP_CLIENT, "same-id", "10.0.0.3")).doesNotThrowAnyException();
    }

    @Test
    void forwardedForIsBelievedOnlyFromTrustedProxies() {
        LoginAttemptLimiter l = new LoginAttemptLimiter(
                new LoginLimitProperties(null, null, null, List.of("127.0.0.1"), null), clock);
        MockHttpServletRequest request = new MockHttpServletRequest();
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        try {
            request.setRemoteAddr("127.0.0.1");
            request.addHeader("X-Forwarded-For", "1.1.1.1, 203.0.113.7");
            assertThat(l.currentClientIp()).isEqualTo("203.0.113.7");

            request.setRemoteAddr("198.51.100.4"); // not a trusted proxy: header ignored
            assertThat(l.currentClientIp()).isEqualTo("198.51.100.4");
        } finally {
            RequestContextHolder.resetRequestAttributes();
        }
    }

    @Test
    void clientIpHeaderIsBelievedOnlyWithTheProxySecret() {
        LoginAttemptLimiter l = new LoginAttemptLimiter(
                new LoginLimitProperties(null, null, null, List.of(), "s3cret-value"), clock);
        MockHttpServletRequest request = new MockHttpServletRequest();
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        try {
            request.setRemoteAddr("76.76.21.9"); // e.g. a Vercel function: not a fixed address
            request.addHeader(LoginAttemptLimiter.CLIENT_IP_HEADER, "203.0.113.7");
            assertThat(l.currentClientIp()).isEqualTo("76.76.21.9"); // no secret

            request.addHeader(LoginAttemptLimiter.PROXY_SECRET_HEADER, "wrong");
            assertThat(l.currentClientIp()).isEqualTo("76.76.21.9");

            request.removeHeader(LoginAttemptLimiter.PROXY_SECRET_HEADER);
            request.addHeader(LoginAttemptLimiter.PROXY_SECRET_HEADER, "s3cret-value");
            assertThat(l.currentClientIp()).isEqualTo("203.0.113.7");

            request.removeHeader(LoginAttemptLimiter.CLIENT_IP_HEADER);
            request.addHeader(LoginAttemptLimiter.CLIENT_IP_HEADER, "not an ip");
            assertThat(l.currentClientIp()).isEqualTo("76.76.21.9");
        } finally {
            RequestContextHolder.resetRequestAttributes();
        }
    }
}
