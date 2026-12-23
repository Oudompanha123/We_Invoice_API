package com.spring.app.service.webhook;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.spring.app.domain.erp.ErpSystem;
import com.spring.app.domain.erp.ErpSystemRepository;
import com.spring.app.domain.invoice.Invoice;
import com.spring.app.domain.webhook.WebhookDelivery;
import com.spring.app.domain.webhook.WebhookDeliveryRepository;
import com.spring.app.enums.InvoiceStatus;
import com.spring.app.exception.BusinessException;
import com.spring.app.payload.webhook.InvoiceEventData;
import com.spring.app.payload.webhook.WebhookDeliveryResponse;
import com.spring.app.payload.webhook.WebhookEvent;
import com.spring.app.payload.webhook.WebhookTestResponse;
import com.spring.app.util.SecretGenerator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Webhooks to ERP systems.
 * <ul>
 *   <li>invoice.received: another company's ERP pushed an invoice whose customer tax ID is this company's</li>
 *   <li>invoice.updated: the status of such an invoice changed (data.previous_status)</li>
 *   <li>ping: "Send test event" in Settings</li>
 * </ul>
 * Events are stored with the invoice change (same transaction) and sent by WebhookDispatcher.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class WebhookService {

    public static final String INVOICE_RECEIVED = "invoice.received";
    public static final String INVOICE_UPDATED = "invoice.updated";
    public static final String PING = "ping";

    private final ErpSystemRepository erpSystemRepository;
    private final WebhookDeliveryRepository deliveryRepository;
    private final WebhookSender sender;
    private final ObjectMapper objectMapper;
    private final com.spring.app.service.khqr.KhqrService khqrService;
    private final com.spring.app.service.caminv.VerificationUrlService verificationUrls;

    /** An invoice as it was saved by one push, with what it was before (null when new). */
    public record PushedInvoice(Invoice invoice, boolean created, InvoiceStatus previousStatus,
                                String previousCustomerTaxId) {
    }

    /** Queues invoice.received / invoice.updated for the customers' ERP systems. Runs in the push transaction. */
    @Transactional(propagation = Propagation.MANDATORY)
    public int invoicesPushed(ErpSystem from, List<PushedInvoice> pushed) {
        Set<String> customerTins = pushed.stream()
                .map(p -> p.invoice().getCustomerTaxId())
                .filter(StringUtils::hasText)
                .collect(Collectors.toSet());
        if (customerTins.isEmpty()) return 0;

        Long senderOwner = from.getOwner().getUserId();
        Map<String, List<ErpSystem>> receiversByTin = erpSystemRepository.findAllActiveByVatTinIn(customerTins).stream()
                // A company's own ERP systems are not "receivers" of its invoices
                .filter(e -> !e.getOwner().getUserId().equals(senderOwner))
                .filter(e -> StringUtils.hasText(e.getApiEndpoint()))
                .collect(Collectors.groupingBy(ErpSystem::getVatTin));
        if (receiversByTin.isEmpty()) return 0;

        List<WebhookDelivery> deliveries = new ArrayList<>();
        Instant now = Instant.now();
        for (PushedInvoice p : pushed) {
            Invoice invoice = p.invoice();
            List<ErpSystem> receivers = receiversByTin.get(invoice.getCustomerTaxId());
            if (receivers == null) continue;

            String type;
            String previousStatus = null;
            if (p.created() || !invoice.getCustomerTaxId().equals(p.previousCustomerTaxId())) {
                type = INVOICE_RECEIVED;
            } else if (p.previousStatus() != invoice.getStatus()) {
                type = INVOICE_UPDATED;
                previousStatus = p.previousStatus() == null ? null : p.previousStatus().name();
            } else {
                continue; // nothing the customer needs to hear about
            }
            InvoiceEventData data = InvoiceEventData.of(from, invoice, previousStatus, khqrService.payloadFor(invoice),
                    verificationUrls.urlFor(invoice));
            for (ErpSystem receiver : receivers) {
                deliveries.add(newDelivery(receiver, type, data, now));
            }
        }
        deliveryRepository.saveAll(deliveries);
        if (!deliveries.isEmpty()) {
            log.info("Queued {} webhook event(s) from ERP system {}", deliveries.size(), from.getId());
        }
        return deliveries.size();
    }

    /** Sends a ping right away (not stored, not retried) so the company can check its URL and signature check. */
    public WebhookTestResponse sendTest(ErpSystem erp) {
        if (!StringUtils.hasText(erp.getApiEndpoint())) {
            throw new BusinessException("Set the Webhook URL (API Endpoint) first", "WEBHOOK_URL_MISSING");
        }
        String eventId = newEventId();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("erp_system", erp.getSystemName());
        data.put("company_name", erp.getCompanyName());
        data.put("message", "Test event from We-Invoice. Check the signature with your API key.");
        String body = toJson(new WebhookEvent(eventId, PING, Instant.now(), data));
        WebhookSender.Result r = sender.send(erp.getApiEndpoint(), erp.getApiKey(), eventId, PING, body);
        log.info("Webhook test for ERP system {}: delivered={} status={}", erp.getId(), r.delivered(), r.statusCode());
        return new WebhookTestResponse(r.delivered(), eventId, r.statusCode(), r.error(), r.durationMs());
    }

    @Transactional(readOnly = true)
    public List<WebhookDeliveryResponse> recentDeliveries(ErpSystem erp) {
        return deliveryRepository.findByErpSystemIdOrderByIdDesc(erp.getId(), PageRequest.of(0, 20)).stream()
                .map(WebhookDeliveryResponse::of)
                .toList();
    }

    /** Puts a failed delivery back in the queue with a fresh set of attempts. */
    @Transactional
    public WebhookDeliveryResponse retry(ErpSystem erp, Long deliveryId) {
        WebhookDelivery d = deliveryRepository.findById(deliveryId)
                .filter(x -> x.getErpSystem().getId().equals(erp.getId()))
                .orElseThrow(() -> BusinessException.notFound("Webhook delivery", deliveryId));
        if (d.getStatus() != WebhookDelivery.State.FAILED) {
            throw new BusinessException("Only a failed delivery can be retried", "INVALID_STATE");
        }
        d.setStatus(WebhookDelivery.State.PENDING);
        d.setAttempts(0);
        d.setNextAttemptAt(Instant.now());
        d.setLastError(null);
        return WebhookDeliveryResponse.of(d);
    }

    private WebhookDelivery newDelivery(ErpSystem receiver, String type, Object data, Instant now) {
        String eventId = newEventId();
        return WebhookDelivery.builder()
                .erpSystem(receiver)
                .eventId(eventId)
                .eventType(type)
                .payload(toJson(new WebhookEvent(eventId, type, now, data)))
                .status(WebhookDelivery.State.PENDING)
                .nextAttemptAt(now)
                .build();
    }

    private static String newEventId() {
        return "evt_" + SecretGenerator.hex(16);
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Webhook event could not be written as JSON", e);
        }
    }
}
