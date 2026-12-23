package com.spring.app.service.caminv;

import com.spring.app.config.CamInvProperties;
import com.spring.app.domain.invoice.Invoice;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class VerificationUrlServiceTest {

    private final VerificationUrlService service =
            new VerificationUrlService(new CamInvProperties("https://caminv.example/v/{einvoice_id}?lang=km"));

    @Test
    void erpLinkWinsOtherwiseBuiltFromTheEinvoiceId() {
        Invoice inv = new Invoice();
        assertThat(service.urlFor(inv)).isNull();
        inv.setEinvoiceId("EI/001 #2");
        assertThat(service.urlFor(inv)).isEqualTo("https://caminv.example/v/EI%2F001%20%232?lang=km");
        inv.setVerificationUrl("https://erp-sent.example/link");
        assertThat(service.urlFor(inv)).isEqualTo("https://erp-sent.example/link");
    }

    @Test
    void offWithoutATemplateAndBadTemplatesStopStartup() {
        Invoice inv = new Invoice();
        inv.setEinvoiceId("EI-1");
        assertThat(new VerificationUrlService(new CamInvProperties("")).urlFor(inv)).isNull();
        assertThatThrownBy(() -> new VerificationUrlService(new CamInvProperties("https://x.example/verify")))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new VerificationUrlService(new CamInvProperties("ftp://x/{einvoice_id}")))
                .isInstanceOf(IllegalStateException.class);
    }
}
