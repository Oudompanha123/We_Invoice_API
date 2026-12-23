package com.spring.app.service.caminv;

import com.spring.app.config.CamInvProperties;
import com.spring.app.domain.invoice.Invoice;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * The CamInvoice verification link of an invoice: the one the ERP sent, otherwise one built from the
 * E-Invoice ID with app.caminv.verification-url-template.
 */
@Service
@Slf4j
public class VerificationUrlService {

    private final String template;

    public VerificationUrlService(CamInvProperties properties) {
        String t = properties == null ? null : properties.verificationUrlTemplate();
        if (StringUtils.hasText(t)) {
            String lower = t.trim().toLowerCase(Locale.ROOT);
            if (!t.contains(CamInvProperties.PLACEHOLDER)
                    || !(lower.startsWith("https://") || lower.startsWith("http://"))) {
                throw new IllegalStateException("app.caminv.verification-url-template must be an http(s) URL containing "
                        + CamInvProperties.PLACEHOLDER + ", e.g. https://example.gov.kh/verify/" + CamInvProperties.PLACEHOLDER);
            }
            this.template = t.trim();
        } else {
            this.template = null;
        }
    }

    /** null when the ERP sent no link and there is no E-Invoice ID or no template. */
    public String urlFor(Invoice invoice) {
        if (StringUtils.hasText(invoice.getVerificationUrl())) {
            return invoice.getVerificationUrl();
        }
        if (template == null || !StringUtils.hasText(invoice.getEinvoiceId())) {
            return null;
        }
        String id = URLEncoder.encode(invoice.getEinvoiceId().trim(), StandardCharsets.UTF_8).replace("+", "%20");
        return template.replace(CamInvProperties.PLACEHOLDER, id);
    }
}
