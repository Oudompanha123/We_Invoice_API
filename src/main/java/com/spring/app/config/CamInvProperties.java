package com.spring.app.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * CamInvoice settings (app.caminv).
 *
 * @param verificationUrlTemplate link printed as the verification QR when the ERP sends an einvoice_id but
 *                                no verification_url, e.g. "https://.../verify/{einvoice_id}". Empty = off.
 */
@ConfigurationProperties(prefix = "app.caminv")
public record CamInvProperties(String verificationUrlTemplate) {

    public static final String PLACEHOLDER = "{einvoice_id}";
}
