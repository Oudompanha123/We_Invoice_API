package com.spring.app.service.webhook;

import com.spring.app.config.WebhookProperties;
import com.spring.app.domain.erp.ErpSystem;
import com.spring.app.domain.webhook.WebhookDelivery;
import com.spring.app.domain.webhook.WebhookDeliveryRepository;
import com.spring.app.enums.Status;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Sends queued webhook deliveries and retries failed ones (WebhookProperties.retryDelaysSeconds).
 * A delivery is claimed with a lease before the HTTP call, so a crash only delays it and
 * several servers never send the same one at the same time.
 */
@Component
@Slf4j
public class WebhookDispatcher {

    private static final int BATCH = 25;
    private static final int MAX_BATCHES_PER_RUN = 20;
    private static final Duration LEASE = Duration.ofMinutes(2);

    private final WebhookDeliveryRepository repository;
    private final WebhookSender sender;
    private final WebhookProperties properties;
    private final TransactionTemplate tx;

    public WebhookDispatcher(WebhookDeliveryRepository repository, WebhookSender sender,
                             WebhookProperties properties, TransactionTemplate tx) {
        this.repository = repository;
        this.sender = sender;
        this.properties = properties;
        this.tx = tx;
    }

    @Scheduled(initialDelay = 15_000, fixedDelayString = "${app.webhook.poll-interval-ms:10000}")
    public void run() {
        if (!properties.enabled()) return;
        try {
            dispatchDue();
        } catch (RuntimeException e) {
            log.error("Webhook dispatch failed", e);
        }
    }

    /** Sends everything that is due now. Returns how many deliveries were attempted. */
    public int dispatchDue() {
        int attempted = 0;
        for (int batch = 0; batch < MAX_BATCHES_PER_RUN; batch++) {
            List<Job> jobs = claim();
            if (jobs.isEmpty()) break;
            for (Job job : jobs) {
                WebhookSender.Result result = job.url() == null
                        ? new WebhookSender.Result(false, null, "The ERP system was deleted or its webhook URL removed", 0)
                        : sender.send(job.url(), job.secret(), job.eventId(), job.eventType(), job.payload());
                finish(job, result, job.url() == null);
                attempted++;
            }
        }
        return attempted;
    }

    private record Job(Long id, int attempt, String url, String secret, String eventId, String eventType, String payload) {
    }

    private List<Job> claim() {
        return tx.execute(status -> {
            Instant now = Instant.now();
            List<Job> jobs = new ArrayList<>();
            for (WebhookDelivery d : repository.lockDue(now, PageRequest.of(0, BATCH))) {
                d.setAttempts(d.getAttempts() + 1);
                d.setLastAttemptAt(now);
                d.setNextAttemptAt(now.plus(LEASE));
                ErpSystem erp = d.getErpSystem();
                boolean usable = erp.getStatus() == Status.ACTIVE && erp.getApiEndpoint() != null && erp.getApiKey() != null;
                jobs.add(new Job(d.getId(), d.getAttempts(), usable ? erp.getApiEndpoint() : null, erp.getApiKey(),
                        d.getEventId(), d.getEventType(), d.getPayload()));
            }
            return jobs;
        });
    }

    private void finish(Job job, WebhookSender.Result result, boolean giveUp) {
        tx.executeWithoutResult(status -> repository.findById(job.id()).ifPresent(d -> {
            d.setLastStatusCode(result.statusCode());
            d.setLastError(result.error() == null ? null
                    : result.error().length() > 500 ? result.error().substring(0, 500) : result.error());
            if (result.delivered()) {
                d.setStatus(WebhookDelivery.State.DELIVERED);
                d.setDeliveredAt(Instant.now());
                d.setNextAttemptAt(null);
            } else if (giveUp || job.attempt() >= properties.maxAttempts()) {
                d.setStatus(WebhookDelivery.State.FAILED);
                d.setNextAttemptAt(null);
                log.warn("Webhook {} ({}) to ERP system gave up after {} attempt(s): {}",
                        d.getEventId(), d.getEventType(), job.attempt(), result.error());
            } else {
                long delay = properties.retryDelaysSeconds().get(job.attempt() - 1);
                d.setNextAttemptAt(Instant.now().plusSeconds(delay));
            }
        }));
    }
}
