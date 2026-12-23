package com.spring.app.service.webhook;

import com.spring.app.config.WebhookProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;

/** One signed POST to an ERP's webhook URL. Redirects are not followed. */
@Component
@Slf4j
public class WebhookSender {

    public static final String USER_AGENT = "WeInvoice-Webhook/1.0";

    private final WebhookUrlPolicy urlPolicy;
    private final HttpClient client;
    private final Duration requestTimeout;

    public WebhookSender(WebhookUrlPolicy urlPolicy, WebhookProperties properties) {
        this.urlPolicy = urlPolicy;
        this.client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(properties.connectTimeoutSeconds()))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        this.requestTimeout = Duration.ofSeconds(properties.requestTimeoutSeconds());
    }

    public record Result(boolean delivered, Integer statusCode, String error, long durationMs) {
    }

    public Result send(String url, String secret, String eventId, String eventType, String body) {
        long started = System.nanoTime();
        String refused = urlPolicy.checkTarget(url);
        if (refused != null) {
            return new Result(false, null, refused, 0);
        }
        long timestamp = Instant.now().getEpochSecond();
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(requestTimeout)
                .header("Content-Type", "application/json; charset=utf-8")
                .header("User-Agent", USER_AGENT)
                .header("X-WeInvoice-Event", eventType)
                .header("X-WeInvoice-Event-Id", eventId)
                .header("X-WeInvoice-Timestamp", Long.toString(timestamp))
                .header("X-WeInvoice-Signature", WebhookSigner.signature(secret, timestamp, body))
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();
        try {
            HttpResponse<Void> response = client.send(request, HttpResponse.BodyHandlers.discarding());
            int code = response.statusCode();
            boolean ok = code >= 200 && code < 300;
            return new Result(ok, code, ok ? null : "The ERP answered HTTP " + code, elapsed(started));
        } catch (HttpTimeoutException e) {
            return new Result(false, null, "No answer within " + requestTimeout.toSeconds() + " seconds", elapsed(started));
        } catch (IOException e) {
            String reason = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            return new Result(false, null, "Could not reach the webhook URL: " + truncate(reason), elapsed(started));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new Result(false, null, "Interrupted", elapsed(started));
        }
    }

    private static long elapsed(long started) {
        return (System.nanoTime() - started) / 1_000_000;
    }

    private static String truncate(String s) {
        return s.length() > 300 ? s.substring(0, 300) : s;
    }
}
