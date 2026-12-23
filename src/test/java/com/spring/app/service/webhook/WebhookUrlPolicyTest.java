package com.spring.app.service.webhook;

import com.spring.app.config.WebhookProperties;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class WebhookUrlPolicyTest {

    private final WebhookUrlPolicy production =
            new WebhookUrlPolicy(new WebhookProperties(true, null, null, false, true, null, null));

    @Test
    void productionRefusesInternalAddressesAndPlainHttp() {
        assertThat(production.checkTarget("https://127.0.0.1/hook")).contains("private or local");
        assertThat(production.checkTarget("https://localhost:8080/hook")).contains("private or local");
        assertThat(production.checkTarget("https://10.1.2.3/hook")).contains("private or local");
        assertThat(production.checkTarget("https://192.168.1.10/hook")).contains("private or local");
        assertThat(production.checkTarget("https://169.254.169.254/latest/meta-data")).contains("private or local");
        assertThat(production.checkTarget("https://[::1]/hook")).contains("private or local");
        assertThat(production.checkTarget("http://8.8.8.8/hook")).contains("https://");
        assertThat(production.checkTarget("ftp://8.8.8.8/hook")).contains("https://");
        assertThat(production.checkTarget("https://user:pw@8.8.8.8/hook")).contains("user name");
        assertThat(production.checkTarget("https://8.8.8.8/hook")).isNull();
    }

    @Test
    void normalizeAddsHttpsOnlyWhenThereIsNoScheme() {
        assertThat(WebhookUrlPolicy.normalize(" erp.example.com/hook ")).isEqualTo("https://erp.example.com/hook");
        assertThat(WebhookUrlPolicy.normalize("http://erp.local:8080/hook")).isEqualTo("http://erp.local:8080/hook");
        assertThat(WebhookUrlPolicy.normalize("ftp://erp.example.com")).isEqualTo("ftp://erp.example.com");
        assertThat(WebhookUrlPolicy.normalize("  ")).isNull();
    }
}
