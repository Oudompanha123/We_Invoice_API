package com.spring.app.payload.webhook;

/** Result of "Send test event": delivered is true when the ERP answered 2xx. */
public record WebhookTestResponse(boolean delivered, String eventId, Integer statusCode, String error, long durationMs) {
}
