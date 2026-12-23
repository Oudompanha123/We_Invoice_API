package com.spring.app.payload.webhook;

import java.time.Instant;

/**
 * Body of every webhook call (snake_case JSON):
 * {"id": "evt_...", "type": "invoice.received", "created_at": "...", "data": {...}}
 */
public record WebhookEvent(String id, String type, Instant createdAt, Object data) {
}
