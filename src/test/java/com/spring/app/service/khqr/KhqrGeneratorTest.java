package com.spring.app.service.khqr;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class KhqrGeneratorTest {

    private static final long CREATED = 1_710_403_200_000L; // 14 Mar 2024

    /** Splits "IILLvalue..." into id -> value (one level). */
    private static Map<String, String> tags(String s) {
        Map<String, String> out = new LinkedHashMap<>();
        int i = 0;
        while (i < s.length()) {
            String id = s.substring(i, i + 2);
            int len = Integer.parseInt(s.substring(i + 2, i + 4));
            out.put(id, s.substring(i + 4, i + 4 + len));
            i += 4 + len;
        }
        return out;
    }

    @Test
    void crcIsCcittFalse() {
        assertThat(KhqrGenerator.crc16("123456789")).isEqualTo("29B1"); // standard check value
    }

    @Test
    void individualAccountWithAmount() {
        String qr = KhqrGenerator.generate(new KhqrGenerator.Request("krong@ppcb", null, "PPCBank",
                "Cambodian Security Cops Co., Ltd", "Phnom Penh", "USD", new BigDecimal("1922.340"),
                "AB2024030011", null, CREATED));

        assertThat(KhqrGenerator.hasValidCrc(qr)).isTrue();
        Map<String, String> t = tags(qr);
        assertThat(t.keySet()).containsExactly("00", "01", "29", "52", "53", "54", "58", "59", "60", "62", "99", "63");
        assertThat(t.get("00")).isEqualTo("01");
        assertThat(t.get("01")).isEqualTo("12"); // dynamic: has an amount
        assertThat(tags(t.get("29"))).containsEntry("00", "krong@ppcb").containsEntry("02", "PPCBank");
        assertThat(t.get("52")).isEqualTo("5999");
        assertThat(t.get("53")).isEqualTo("840");
        assertThat(t.get("54")).isEqualTo("1922.34");
        assertThat(t.get("58")).isEqualTo("KH");
        assertThat(t.get("59")).isEqualTo("Cambodian Security Cops C"); // 25 characters at most
        assertThat(t.get("60")).isEqualTo("Phnom Penh");
        assertThat(tags(t.get("62"))).containsEntry("01", "AB2024030011");
        assertThat(tags(t.get("99"))).containsEntry("00", Long.toString(CREATED));
    }

    @Test
    void merchantAccountInRielWithoutDecimals() {
        String qr = KhqrGenerator.generate(new KhqrGenerator.Request("shop@aclb", "M12345", null,
                "ខេមបូឌាន Shop", null, "KHR", new BigDecimal("7862371.40"), null, null, CREATED));
        Map<String, String> t = tags(qr);
        assertThat(t).doesNotContainKey("29").doesNotContainKey("62");
        assertThat(tags(t.get("30"))).containsEntry("00", "shop@aclb").containsEntry("01", "M12345");
        assertThat(t.get("53")).isEqualTo("116");
        assertThat(t.get("54")).isEqualTo("7862371");
        assertThat(t.get("59")).isEqualTo("Shop"); // Khmer dropped: the field is ASCII only
        assertThat(t.get("60")).isEqualTo("Phnom Penh"); // default city
        assertThat(KhqrGenerator.hasValidCrc(qr)).isTrue();
    }

    @Test
    void staticCodeWithoutAmountAndOtherCurrenciesRefused() {
        String qr = KhqrGenerator.generate(new KhqrGenerator.Request("a@b", null, null, "A", null, "USD",
                null, null, null, CREATED));
        assertThat(tags(qr).get("01")).isEqualTo("11");
        assertThat(tags(qr)).doesNotContainKey("54");
        assertThatThrownBy(() -> KhqrGenerator.generate(new KhqrGenerator.Request("a@b", null, null, "A", null,
                "EUR", BigDecimal.ONE, null, null, CREATED))).isInstanceOf(IllegalArgumentException.class);
        assertThat(KhqrGenerator.hasValidCrc(qr.substring(0, qr.length() - 1) + "0")).isEqualTo(qr.endsWith("0"));
    }
}
