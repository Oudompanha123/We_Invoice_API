package com.spring.app.service.khqr;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.Locale;

/**
 * Builds a KHQR payload (Bakong's EMVCo merchant-presented QR):
 * <pre>
 * 00 payload format "01"        01 initiation: 11 static, 12 with an amount
 * 29 individual account         (00 Bakong account ID, 01 account information, 02 acquiring bank)
 *   or 30 merchant account      (00 Bakong account ID, 01 merchant ID, 02 acquiring bank)
 * 52 category "5999"            53 currency: 840 USD, 116 KHR      54 amount
 * 58 country "KH"               59 merchant name (25)              60 city (15)
 * 62 additional data            (01 bill number, 02 mobile number, 03 store label)
 * 99 timestamp                  (00 creation time in milliseconds)
 * 63 CRC-16/CCITT-FALSE over everything before it, including "6304"
 * </pre>
 */
public final class KhqrGenerator {

    private KhqrGenerator() {
    }

    /**
     * @param bakongAccountId   e.g. "krong@ppcb" (required)
     * @param merchantId        set for a merchant account (tag 30); null for an individual account (tag 29)
     * @param acquiringBank     e.g. "Phnom Penh Commercial Bank" (optional)
     * @param merchantName      shown by the banking app; non-ASCII characters are dropped
     * @param city              default "Phnom Penh"
     * @param currency          USD or KHR
     * @param amount            null for a static code without an amount
     * @param billNumber        the invoice number (optional)
     * @param mobileNumber      optional
     * @param createdAtMillis   creation time (tag 99)
     */
    public record Request(String bakongAccountId, String merchantId, String acquiringBank, String merchantName,
                          String city, String currency, BigDecimal amount, String billNumber, String mobileNumber,
                          long createdAtMillis) {
    }

    public static String generate(Request r) {
        if (r.bakongAccountId() == null || r.bakongAccountId().isBlank()) {
            throw new IllegalArgumentException("A Bakong account ID is required");
        }
        String currencyCode = switch (r.currency() == null ? "" : r.currency().toUpperCase(Locale.ROOT)) {
            case "USD" -> "840";
            case "KHR" -> "116";
            default -> throw new IllegalArgumentException("KHQR supports only USD and KHR");
        };
        boolean withAmount = r.amount() != null && r.amount().signum() > 0;
        boolean merchant = r.merchantId() != null && !r.merchantId().isBlank();

        StringBuilder account = new StringBuilder();
        account.append(tag("00", ascii(r.bakongAccountId(), 32)));
        if (merchant) {
            account.append(tag("01", ascii(r.merchantId(), 32)));
        }
        appendIfPresent(account, "02", ascii(r.acquiringBank(), 32));

        StringBuilder additional = new StringBuilder();
        appendIfPresent(additional, "01", ascii(r.billNumber(), 25));
        appendIfPresent(additional, "02", ascii(r.mobileNumber(), 25));

        StringBuilder s = new StringBuilder();
        s.append(tag("00", "01"));
        s.append(tag("01", withAmount ? "12" : "11"));
        s.append(tag(merchant ? "30" : "29", account.toString()));
        s.append(tag("52", "5999"));
        s.append(tag("53", currencyCode));
        if (withAmount) {
            s.append(tag("54", amount(r.amount(), currencyCode)));
        }
        s.append(tag("58", "KH"));
        String name = ascii(r.merchantName(), 25);
        s.append(tag("59", name.isEmpty() ? "Merchant" : name));
        String city = ascii(r.city(), 15);
        s.append(tag("60", city.isEmpty() ? "Phnom Penh" : city));
        if (!additional.isEmpty()) {
            s.append(tag("62", additional.toString()));
        }
        s.append(tag("99", tag("00", Long.toString(r.createdAtMillis()))));
        s.append("6304");
        return s + crc16(s.toString());
    }

    /** CRC-16/CCITT-FALSE (poly 0x1021, init 0xFFFF), 4 upper-case hex digits. */
    public static String crc16(String data) {
        int crc = 0xFFFF;
        for (byte b : data.getBytes(StandardCharsets.UTF_8)) {
            crc ^= (b & 0xFF) << 8;
            for (int i = 0; i < 8; i++) {
                crc = (crc & 0x8000) != 0 ? (crc << 1) ^ 0x1021 : crc << 1;
                crc &= 0xFFFF;
            }
        }
        return String.format("%04X", crc);
    }

    /** True when the last 4 characters are the right CRC of the rest. */
    public static boolean hasValidCrc(String payload) {
        return payload != null && payload.length() > 8
                && payload.substring(payload.length() - 8, payload.length() - 4).equals("6304")
                && crc16(payload.substring(0, payload.length() - 4)).equals(payload.substring(payload.length() - 4));
    }

    private static String amount(BigDecimal amount, String currencyCode) {
        // Riel has no decimals; dollars up to 2
        BigDecimal a = currencyCode.equals("116")
                ? amount.setScale(0, RoundingMode.HALF_UP)
                : amount.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros();
        String text = a.toPlainString();
        if (text.length() > 13) {
            throw new IllegalArgumentException("Amount is too large for KHQR");
        }
        return text;
    }

    private static String tag(String id, String value) {
        if (value.length() > 99) {
            throw new IllegalArgumentException("KHQR field " + id + " is longer than 99 characters");
        }
        return id + String.format("%02d", value.length()) + value;
    }

    private static void appendIfPresent(StringBuilder sb, String id, String value) {
        if (!value.isEmpty()) {
            sb.append(tag(id, value));
        }
    }

    /** Printable ASCII only (accents removed, Khmer dropped), single spaces, at most max characters. */
    static String ascii(String value, int max) {
        if (value == null) return "";
        String plain = Normalizer.normalize(value, Normalizer.Form.NFD)
                .replaceAll("[^\\x20-\\x7E]", "")
                .replaceAll("\\s+", " ")
                .trim();
        return plain.length() > max ? plain.substring(0, max).trim() : plain;
    }
}
