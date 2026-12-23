package com.spring.app.payload.webhook;

import com.spring.app.domain.webhook.WebhookDelivery;

import java.time.Instant;

/** A webhook delivery as listed in Settings > ERP Integration > details. */
public record WebhookDeliveryResponse(Long id, String eventId, String eventType, String status, int attempts,
                                      Integer lastStatusCode, String lastError, Instant createdAt,
                                      Instant lastAttemptAt, Instant nextAttemptAt, Instant deliveredAt) {

    public static WebhookDeliveryResponse of(WebhookDelivery d) {
        return new WebhookDeliveryResponse(d.getId(), d.getEventId(), d.getEventType(), d.getStatus().name(),
                d.getAttempts(), d.getLastStatusCode(), d.getLastError(), d.getCreatedAt(), d.getLastAttemptAt(),
                d.getStatus() == WebhookDelivery.State.PENDING ? d.getNextAttemptAt() : null, d.getDeliveredAt());
    }
}
