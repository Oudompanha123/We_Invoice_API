package com.spring.app.service.openapi;

import com.spring.app.service.webhook.WebhookService;

import com.spring.app.domain.erp.ErpSystem;
import com.spring.app.domain.erp.ErpSystemRepository;
import com.spring.app.domain.invoice.Invoice;
import com.spring.app.domain.invoice.InvoiceLine;
import com.spring.app.domain.invoice.InvoiceRepository;
import com.spring.app.enums.Status;
import com.spring.app.exception.BusinessException;
import com.spring.app.payload.openapi.*;
import com.spring.app.security.ratelimit.LoginAttemptLimiter;
import com.spring.app.util.JwtUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Open API used by ERP systems: client-credential token and invoice push. */
@Service
@RequiredArgsConstructor
@Slf4j
public class ErpOpenApiService {

    private final ErpSystemRepository erpSystemRepository;
    private final InvoiceRepository invoiceRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;
    private final LoginAttemptLimiter limiter;
    private final com.spring.app.service.webhook.WebhookService webhookService;

    @Value("${app.erp.access-ttl-seconds:3600}")
    private long erpAccessTtlSeconds;

    @Transactional(readOnly = true)
    public ErpTokenResponse issueToken(ErpTokenRequest request) {
        limiter.check(LoginAttemptLimiter.Scope.ERP_CLIENT, request.clientId());
        ErpSystem erp = erpSystemRepository.findByClientIdAndStatus(request.clientId().trim(), Status.ACTIVE)
                .orElse(null);
        if (erp == null || erp.getClientSecretHash() == null
                || !passwordEncoder.matches(request.clientSecret(), erp.getClientSecretHash())) {
            log.warn("ERP token request rejected for client_id {}", request.clientId());
            limiter.failed(LoginAttemptLimiter.Scope.ERP_CLIENT, request.clientId());
            throw BusinessException.unauthorized("Invalid client_id or client_secret");
        }
        limiter.succeeded(LoginAttemptLimiter.Scope.ERP_CLIENT, request.clientId());
        String token = jwtUtil.generateErpAccessToken(erp.getId(), erp.getClientId(), erpAccessTtlSeconds);
        return new ErpTokenResponse(token, "Bearer", erpAccessTtlSeconds);
    }

    /** Creates new invoices and updates ones already sent (matched by invoice_no). */
    @Transactional
    public InvoiceIngestResponse ingest(Jwt token, InvoiceIngestRequest request) {
        ErpSystem erp = currentErp(token);

        Set<String> seen = new HashSet<>();
        for (InvoiceIngestItem item : request.invoices()) {
            if (!seen.add(item.invoiceNo().trim())) {
                throw new BusinessException("invoice_no " + item.invoiceNo() + " appears more than once in this request",
                        "DUPLICATE_INVOICE_NO");
            }
        }

        Map<String, Invoice> existing = invoiceRepository.findByErpSystemIdAndInvoiceNoIn(erp.getId(), seen).stream()
                .collect(Collectors.toMap(Invoice::getInvoiceNo, Function.identity()));

        int created = 0;
        int updated = 0;
        List<Invoice> toSave = new java.util.ArrayList<>(request.invoices().size());
        List<WebhookService.PushedInvoice> pushed = new java.util.ArrayList<>(request.invoices().size());
        for (InvoiceIngestItem item : request.invoices()) {
            String invoiceNo = item.invoiceNo().trim();
            Invoice invoice = existing.get(invoiceNo);
            boolean isNew = invoice == null;
            com.spring.app.enums.InvoiceStatus previousStatus = isNew ? null : invoice.getStatus();
            String previousCustomerTaxId = isNew ? null : invoice.getCustomerTaxId();
            if (isNew) {
                invoice = new Invoice();
                invoice.setErpSystem(erp);
                invoice.setInvoiceNo(invoiceNo);
                created++;
            } else {
                updated++;
            }
            apply(invoice, item, erp);
            toSave.add(invoice);
            pushed.add(new WebhookService.PushedInvoice(invoice, isNew, previousStatus, previousCustomerTaxId));
        }
        invoiceRepository.saveAll(toSave);
        // Tell the customers' ERP systems (stored now, sent by WebhookDispatcher)
        webhookService.invoicesPushed(erp, pushed);

        log.info("ERP system {} pushed {} invoices ({} new, {} updated)", erp.getId(), toSave.size(), created, updated);
        return new InvoiceIngestResponse(toSave.size(), created, updated);
    }

    /** The token must belong to an ERP system that is still active and has not been given a new client id. */
    private ErpSystem currentErp(Jwt token) {
        Object id = token.getClaim("erpSystemId");
        if (id == null) {
            throw BusinessException.forbidden("Not an ERP client token");
        }
        ErpSystem erp = erpSystemRepository.findByIdAndStatus(Long.valueOf(id.toString()), Status.ACTIVE)
                .orElseThrow(() -> BusinessException.unauthorized("ERP system is no longer active"));
        if (!StringUtils.hasText(erp.getClientId()) || !erp.getClientId().equals(token.getClaimAsString("username"))) {
            throw BusinessException.unauthorized("ERP credentials have changed: request a new token");
        }
        return erp;
    }

    private static void apply(Invoice invoice, InvoiceIngestItem item, ErpSystem erp) {
        invoice.setInvoiceDate(item.invoiceDate());
        invoice.setEinvoiceId(trim(item.einvoiceId()));
        invoice.setCustomerName(trim(item.customerName()));
        invoice.setCustomerTaxId(trim(item.customerTaxId()));
        invoice.setSellerName(StringUtils.hasText(item.sellerName()) ? item.sellerName().trim() : erp.getCompanyName());
        invoice.setSellerTaxId(StringUtils.hasText(item.sellerTaxId()) ? item.sellerTaxId().trim() : erp.getVatTin());
        invoice.setAmount(item.amount());
        invoice.setVatAmount(item.vatAmount());
        invoice.setCurrencyCode(item.currencyCode());
        invoice.setStatus(item.status());
        invoice.setIssueDateTime(item.issueDateTime());
        invoice.setDueDateTime(item.dueDateTime());
        invoice.setNote(trim(item.note()));
        invoice.setSellerNameKh(trim(item.sellerNameKh()));
        invoice.setSellerAddress(trim(item.sellerAddress()));
        invoice.setSellerAddressKh(trim(item.sellerAddressKh()));
        invoice.setSellerPhone(trim(item.sellerPhone()));
        invoice.setCustomerNameKh(trim(item.customerNameKh()));
        invoice.setCustomerAddress(trim(item.customerAddress()));
        invoice.setCustomerAddressKh(trim(item.customerAddressKh()));
        invoice.setCustomerPhone(trim(item.customerPhone()));
        invoice.setExchangeRate(item.exchangeRate());
        invoice.setVatRate(item.vatRate());
        invoice.setPaymentBankName(trim(item.paymentBankName()));
        invoice.setPaymentAccountNo(trim(item.paymentAccountNo()));
        invoice.setPaymentAccountName(trim(item.paymentAccountName()));
        invoice.setKhqr(trim(item.khqr()));
        invoice.setBakongAccountId(trim(item.bakongAccountId()));
        invoice.setVerificationUrl(trim(item.verificationUrl()));
        if (item.items() != null) {
            invoice.replaceLines(item.items().stream().map(ErpOpenApiService::toLine).toList());
        }
    }

    private static InvoiceLine toLine(InvoiceIngestLine l) {
        BigDecimal discount = l.discount() == null ? BigDecimal.ZERO : l.discount();
        BigDecimal amount = l.amount() != null ? l.amount()
                : l.quantity().multiply(l.unitPrice()).subtract(discount).max(BigDecimal.ZERO)
                        .setScale(2, java.math.RoundingMode.HALF_UP);
        return InvoiceLine.builder()
                .description(l.description().strip())
                .quantity(l.quantity())
                .unitPrice(l.unitPrice())
                .discount(discount)
                .amount(amount)
                .build();
    }

    private static String trim(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }
}
