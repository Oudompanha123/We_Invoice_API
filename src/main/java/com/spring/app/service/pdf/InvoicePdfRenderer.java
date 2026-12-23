package com.spring.app.service.pdf;

import com.spring.app.domain.invoice.Invoice;
import com.spring.app.domain.invoice.InvoiceLine;
import com.spring.app.service.pdf.FontLibrary.Face;
import com.spring.app.service.pdf.PdfCanvas.Align;
import com.spring.app.service.pdf.PdfCanvas.Style;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Renders an invoice as the bilingual Khmer / English TAX INVOICE of the Figma design
 * ("Sample Invoice_Template"). Coordinates below are the template's px (1150 x 1626 page,
 * 50 px margins); PdfCanvas maps them onto A4.
 *
 * <p>Sections without data are left out (seller Khmer name, VAT TIN boxes, KHQR card, payment
 * method, exchange-rate row, verification QR, note), and the item table and notes continue on a
 * new page when they do not fit.
 */
@Component
public class InvoicePdfRenderer {

    // Layout (template px)
    private static final float L = 50;
    private static final float W = 1050;
    private static final float R = L + W;
    private static final float BOTTOM = PdfCanvas.PAGE_HEIGHT - 50;
    private static final float SIGNATURE_TOP = 1513;

    // Item table columns, relative to L
    private static final float COL_DESC = 58;
    private static final float COL_QTY = 586;
    private static final float COL_UNIT = 677;
    private static final float COL_DISC = 837;
    private static final float COL_AMOUNT = 930;
    /** The description column (Figma: 528 px with 16 px right padding, which long lines may use) */
    private static final float DESC_WIDTH = COL_QTY - COL_DESC - 4;

    // Colours
    private static final int BLACK = 0x000000;
    private static final int RULE = 0xB3B3B3;      // #0000004d on white
    private static final int COLUMN_RULE = 0xB2B2B2;
    private static final int KHQR_RED = 0xE1232E;
    private static final int MUTED = 0x737373;
    private static final int WHITE = 0xFFFFFF;

    // Text styles: Latin face, Khmer face, size px
    private static final Style SELLER_NAME_KH = new Style(Face.INTER_SEMIBOLD, Face.KHMER_SC_SEMIBOLD, 22);
    private static final Style SEMIBOLD_17 = new Style(Face.INTER_SEMIBOLD, Face.KHMER_SC_SEMIBOLD, 17);
    private static final Style HEADER_VALUE = new Style(Face.INTER_SEMIBOLD, Face.KHMER_SEMIBOLD, 17);
    private static final Style LABEL_KH = new Style(Face.INTER_SEMIBOLD, Face.KHMER_SC_SEMIBOLD, 17);
    private static final Style LABEL_EN = new Style(Face.INTER_MEDIUM, Face.KHMER_SC_MEDIUM, 14);
    private static final Style TITLE_KH = new Style(Face.INTER_BOLD, Face.KHMER_SEMIBOLD, 35);
    private static final Style TITLE_EN = new Style(Face.INTER_BOLD, Face.KHMER_SEMIBOLD, 24);
    private static final Style SECTION = new Style(Face.INTER_SEMIBOLD, Face.KHMER_SC_SEMIBOLD, 22);
    private static final Style CUSTOMER_VALUE = new Style(Face.INTER_MEDIUM, Face.KHMER_SC_MEDIUM, 17);
    private static final Style TH_KH = new Style(Face.INTER_SEMIBOLD, Face.KHMER_SC_BOLD, 16);
    private static final Style TH_EN = new Style(Face.INTER_SEMIBOLD, Face.KHMER_SC_BOLD, 14);
    private static final Style TD = new Style(Face.INTER_MEDIUM, Face.KHMER_MEDIUM, 16);
    private static final Style TOTAL = new Style(Face.INTER_MEDIUM, Face.KHMER_SC_MEDIUM, 16);
    private static final Style TOTAL_BOLD = new Style(Face.INTER_BOLD, Face.KHMER_SC_BOLD, 16);
    private static final Style RATE = new Style(Face.INTER_BOLD, Face.KHMER_SC_SEMIBOLD, 16);
    private static final Style PAY_TITLE_KH = new Style(Face.INTER_MEDIUM, Face.KHMER_SC_SEMIBOLD, 16);
    private static final Style MEDIUM_16 = new Style(Face.INTER_MEDIUM, Face.KHMER_SC_MEDIUM, 16);
    private static final Style SEMIBOLD_16 = new Style(Face.INTER_SEMIBOLD, Face.KHMER_SC_SEMIBOLD, 16);
    private static final Style SEMIBOLD_14 = new Style(Face.INTER_SEMIBOLD, Face.KHMER_SC_SEMIBOLD, 14);
    private static final Style NOTE_BODY = new Style(Face.INTER_MEDIUM, Face.KHMER_MEDIUM, 17);
    private static final Style SIGN_KH = new Style(Face.INTER_MEDIUM, Face.KHMER_SC_SEMIBOLD, 16);
    private static final Style VERIFY_TITLE = new Style(Face.INTER_SEMIBOLD, Face.KHMER_SC_SEMIBOLD, 14, BLACK);
    private static final Style VERIFY_SUB = new Style(Face.INTER_MEDIUM, Face.KHMER_SC_MEDIUM, 14, BLACK);
    private static final Style VERIFY_POWERED = new Style(Face.INTER_REGULAR, Face.KHMER_SC_MEDIUM, 14, BLACK);
    private static final Style KHQR_BADGE = new Style(Face.INTER_BOLD, Face.KHMER_SC_BOLD, 21, 0xFFFFFF);
    private static final Style VERIFY_CODE = new Style(Face.INTER_REGULAR, Face.KHMER_SC_MEDIUM, 11, MUTED);

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final char[] KHMER_DIGITS = "០១២៣៤៥៦៧៨៩".toCharArray();

    private final FontLibrary fonts;
    private final com.spring.app.service.khqr.KhqrService khqrService;
    private final com.spring.app.service.caminv.VerificationUrlService verificationUrls;
    private final byte[] khqrLogo;
    private final byte[] caminvLogo;

    public InvoicePdfRenderer(FontLibrary fonts, com.spring.app.service.khqr.KhqrService khqrService,
                              com.spring.app.service.caminv.VerificationUrlService verificationUrls) {
        this.fonts = fonts;
        this.khqrService = khqrService;
        this.verificationUrls = verificationUrls;
        this.khqrLogo = resource("pdf-assets/khqr-logo.png");
        this.caminvLogo = resource("pdf-assets/caminv-logo.png");
    }

    public static String fileName(Invoice invoice) {
        return "invoice-" + invoice.getInvoiceNo().replaceAll("[^A-Za-z0-9._-]", "_") + ".pdf";
    }

    public byte[] render(Invoice invoice) {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PdfCanvas c = new PdfCanvas(doc, fonts);
            float y = header(c, invoice);
            y = title(c, y + 40);
            y = customer(c, invoice, y + 20);
            y = items(c, invoice, y + 20);
            y = footer(c, doc, invoice, y);
            signatures(c, y);
            c.finish();
            doc.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException("Could not render invoice PDF", e);
        }
    }

    // ------------------------------------------------------------------ header

    /** Seller block, right of the (empty) logo slot. Returns its bottom. */
    private float header(PdfCanvas c, Invoice inv) {
        float x = L + 240;
        float width = W - 240;
        float y = L;
        if (StringUtils.hasText(inv.getSellerNameKh())) {
            y += c.text(inv.getSellerNameKh(), SELLER_NAME_KH, x, y) + 4;
        }
        y += c.text(nz(inv.getSellerName()), SEMIBOLD_17, x, y) + 7;

        // Every row of the template is drawn, empty when the ERP did not send the value
        y += c.text("លេខអត្តសញ្ញាណកម្ម អតប (VAT TIN)", SEMIBOLD_17, x, y) + 10;
        tinBoxes(c, inv.getSellerTaxId(), x, y);
        y += 31 + 7;
        List<String> address = new ArrayList<>();
        address.addAll(c.wrap(inv.getSellerAddressKh(), HEADER_VALUE, width - 99));
        address.addAll(c.wrap(inv.getSellerAddress(), HEADER_VALUE, width - 99));
        y = labelledLines(c, "អាសយដ្ឋាន", "Address", address, HEADER_VALUE, 21, x, x + 99, y) + 7;
        List<String> phone = StringUtils.hasText(inv.getSellerPhone()) ? List.of(inv.getSellerPhone()) : List.of();
        y = labelledLines(c, "ទូរស័ព្ទលេខ", "Telephone", phone, HEADER_VALUE, 0, x, x + 99, y) + 7;
        return y - 7;
    }

    /** Empty boxes in the shape of a Cambodian VAT TIN (L000-000000000), for an unknown TIN */
    private static final String EMPTY_TIN = "\u0000\u0000\u0000\u0000-\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000";

    /** VAT TIN as one bordered 22 x 31 box per character; dashes stand alone as "—". */
    private void tinBoxes(PdfCanvas c, String tin, float x, float top) {
        if (!StringUtils.hasText(tin)) {
            tin = EMPTY_TIN;
        }
        float bx = x;
        for (int i = 0; i < tin.length(); ) {
            int cp = tin.codePointAt(i);
            i += Character.charCount(cp);
            if (Character.isWhitespace(cp)) {
                continue;
            }
            boolean dash = cp == '-' || cp == '–' || cp == '—';
            if (!dash) {
                c.roundRect(bx, top, 22, 31, 5, null, BLACK, 1);
            }
            if (cp != 0) {
                c.text(dash ? "—" : new String(Character.toChars(cp)), SEMIBOLD_17, bx + 11, top + 5, 21, Align.CENTER);
            }
            bx += 26;
        }
    }

    /** A Khmer label over its English label, with value lines to the right. Returns the bottom. */
    private float labelledLines(PdfCanvas c, String kh, String en, List<String> lines, Style valueStyle,
                                float lineHeight, float labelX, float valueX, float top) {
        float labelBottom = top + c.text(kh, LABEL_KH, labelX, top) + 4;
        labelBottom += c.text(en, LABEL_EN, labelX, labelBottom);
        float y = top;
        for (String line : lines) {
            y += c.text(line, valueStyle, valueX, y, lineHeight, Align.LEFT);
        }
        return Math.max(labelBottom, y);
    }

    // ------------------------------------------------------------------- title

    private float title(PdfCanvas c, float top) {
        float y = top + c.text("វិក្កយបត្រអាករ", TITLE_KH, L + W / 2, top, 0, Align.CENTER) + 6;
        return y + c.text("TAX INVOICE", TITLE_EN, L + W / 2, y, 0, Align.CENTER);
    }

    // ---------------------------------------------------------------- customer

    private float customer(PdfCanvas c, Invoice inv, float top) {
        float y = top + c.text("អតិថិជន/Customer", SECTION, L, top) + 10;
        float rowsTop = y;

        // Left: customer details, values at +238 (485 wide)
        float valueX = L + 238;
        List<String> name = new ArrayList<>(c.wrap(nz(inv.getCustomerName()), CUSTOMER_VALUE, 485));
        name.addAll(c.wrap(inv.getCustomerNameKh(), CUSTOMER_VALUE, 485));
        y = labelledLines(c, "ឈ្មោះសហគ្រាស ឬ អតិថិជន", "Company Name or Customer", name, CUSTOMER_VALUE, 0,
                L, valueX, y) + 7;
        List<String> address = new ArrayList<>(c.wrap(inv.getCustomerAddressKh(), CUSTOMER_VALUE, 485));
        address.addAll(c.wrap(inv.getCustomerAddress(), CUSTOMER_VALUE, 485));
        y = labelledLines(c, "អាសយដ្ឋាន", "Address", address, CUSTOMER_VALUE, 0, L, valueX, y) + 7;
        y = labelledLines(c, "ទូរស័ព្ទលេខ, ឈ្មោះអ្នកដំណាង", "Telephone No., Representative",
                c.wrap(inv.getCustomerPhone(), CUSTOMER_VALUE, 485), CUSTOMER_VALUE, 0, L, valueX, y) + 7;
        tinBoxes(c, inv.getCustomerTaxId(), valueX, y + 6.5f);
        y = Math.max(labelledLines(c, "លេខអត្តសញ្ញាណកម្ម អតប", "VAT TIN", List.of(), CUSTOMER_VALUE, 0, L, valueX, y),
                y + 6.5f + 31) + 7;
        float leftBottom = y - 7;

        // Right: invoice number and dates, values at +158
        float rx = L + 763;
        float ry = rowsTop;
        ry = labelledLines(c, "លេខរៀងវិក្កយបត្រ", "Invoice No.", c.wrap(inv.getInvoiceNo(), SEMIBOLD_17, 129),
                SEMIBOLD_17, 0, rx, rx + 158, ry) + 7;
        LocalDate issued = inv.getIssueDateTime() != null ? inv.getIssueDateTime().toLocalDate() : inv.getInvoiceDate();
        ry = labelledLines(c, "កាលបរិច្ឆេទ", "Issue Date", List.of(issued.format(DATE)), SEMIBOLD_17, 0,
                rx, rx + 158, ry) + 7;
        String due = inv.getDueDateTime() == null ? "-" : inv.getDueDateTime().toLocalDate().format(DATE);
        ry = labelledLines(c, "ថ្ងៃផុតកំណត់បង់ប្រាក់", "Payment Due Date", List.of(due), SEMIBOLD_17, 0,
                rx, rx + 158, ry);

        return Math.max(leftBottom, ry);
    }

    // ------------------------------------------------------------------- items

    private record Row(String no, List<String[]> desc, String qty, String unit, String discount, String amount) {
    }

    private float items(PdfCanvas c, Invoice inv, float top) {
        String currency = inv.getCurrencyCode();
        List<Row> rows = new ArrayList<>();
        List<InvoiceLine> lines = inv.getLines();
        if (lines == null || lines.isEmpty()) {
            BigDecimal subtotal = subtotal(inv);
            rows.add(new Row("1", description(c, "—"), "1", money(subtotal, currency),
                    money(BigDecimal.ZERO, currency), money(subtotal, currency)));
        } else {
            for (InvoiceLine l : lines) {
                rows.add(new Row(String.valueOf(l.getLineNo()), description(c, l.getDescription()),
                        quantity(l.getQuantity()), money(l.getUnitPrice(), currency),
                        money(l.getDiscount() == null ? BigDecimal.ZERO : l.getDiscount(), currency),
                        money(l.getAmount(), currency)));
            }
        }

        float tableTop = top;
        float y = tableHeader(c, tableTop);
        for (Row row : rows) {
            float h = 24 + 22 * Math.max(1, row.desc().size());
            if (y + h > BOTTOM) {
                closeTable(c, tableTop, y);
                c.newPage();
                tableTop = L;
                y = tableHeader(c, tableTop);
            }
            float t = y + 12;
            c.text(row.no(), TD, L, t, 22, Align.LEFT);
            float dy = t;
            for (String[] d : row.desc()) {
                if (!d[0].isEmpty()) {
                    c.text(d[0], TD, L + COL_DESC + 8, dy, 22, Align.LEFT);
                }
                c.text(d[1], TD, L + COL_DESC + Float.parseFloat(d[2]), dy, 22, Align.LEFT);
                dy += 22;
            }
            c.text(row.qty(), TD, L + COL_UNIT - 16, t, 22, Align.RIGHT);
            c.text(row.unit(), TD, L + COL_DISC - 16, t, 22, Align.RIGHT);
            c.text(row.discount(), TD, L + COL_AMOUNT - 16, t, 22, Align.RIGHT);
            c.text(row.amount(), TD, R, t, 22, Align.RIGHT);
            y += h;
        }
        closeTable(c, tableTop, y);
        return y;
    }

    /** Header row with Khmer and English column names. Returns the top of the first body row. */
    private float tableHeader(PdfCanvas c, float top) {
        c.line(L, top, R, top, 1, RULE);
        float kh = top + 12;
        float en = kh + c.lineHeight(TH_KH, "ល") + 4;
        String[][] cols = {
                {"ល.រ.", "No"}, {"បរិយាយមុខទំនិញឬសេវាកម្ម", "Description"}, {"បរិមាណ", "Quantity"},
                {"ថ្លៃឯកតា", "Unit Price"}, {"បញ្ចុះតម្លៃ", "Discount"}, {"ថ្លៃទំនិញ", "Amount"}};
        float[] anchor = {L, L + COL_DESC, L + COL_UNIT - 16, L + COL_DISC - 16, L + COL_AMOUNT - 16, R};
        for (int i = 0; i < cols.length; i++) {
            Align align = i < 2 ? Align.LEFT : Align.RIGHT;
            c.text(cols[i][0], TH_KH, anchor[i], kh, 0, align);
            c.text(cols[i][1], TH_EN, anchor[i], en, 0, align);
        }
        float bottom = en + c.lineHeight(TH_EN, "No") + 12;
        c.line(L, bottom, R, bottom, 1, BLACK);
        return bottom;
    }

    private void closeTable(PdfCanvas c, float top, float bottom) {
        for (float col : new float[]{COL_QTY, COL_UNIT, COL_DISC, COL_AMOUNT}) {
            c.line(L + col, top, L + col, bottom, 1, COLUMN_RULE);
        }
        c.line(L, bottom, R, bottom, 1, RULE);
    }

    /**
     * Description lines as {bullet, text, indent}: wrapped to the column, "- " lines as bullets
     * (24 px indent), leading spaces kept as indentation.
     */
    private List<String[]> description(PdfCanvas c, String text) {
        List<String[]> out = new ArrayList<>();
        for (String raw : text.replace("\r\n", "\n").split("\n")) {
            boolean bullet = raw.startsWith("- ") || raw.startsWith("• ");
            String body = bullet ? raw.substring(2).strip() : raw.stripTrailing();
            float indent = bullet ? 24 : 0;
            List<String> wrapped = c.wrap(body, TD, DESC_WIDTH - indent);
            for (int i = 0; i < wrapped.size(); i++) {
                out.add(new String[]{bullet && i == 0 ? "•" : "", wrapped.get(i), String.valueOf(indent)});
            }
            if (wrapped.isEmpty()) {
                out.add(new String[]{"", "", "0"});
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ footer

    /** Payment, totals, verification and note. Returns the bottom of the content. */
    private float footer(PdfCanvas c, PDDocument doc, Invoice inv, float tableBottom) throws IOException {
        // Sent by the ERP, or generated from the seller's Bakong account
        String khqrPayload = khqrService.payloadFor(inv);
        boolean khqr = khqrPayload != null;
        boolean bank = StringUtils.hasText(inv.getPaymentBankName()) || StringUtils.hasText(inv.getPaymentAccountNo());
        boolean verification = true; // always drawn, with a QR code of the link or of the invoice details
        List<String[]> note = noteLines(c, inv.getNote());

        // Figma: payment/totals 40 px below the table, verification 190 px below their top and to
        // the right of the note, note 20 px below the taller of payment and totals.
        float leftHeight = khqr ? 254 : bank ? 211 : 0;
        float blockHeight = Math.max(leftHeight, 168);
        float noteHeight = note.isEmpty() ? 0 : 20 + 33 + 24 * note.size() + 20;
        float needed = Math.max(blockHeight + noteHeight, verification ? 190 + 120 : 0);
        float top = tableBottom + 40;
        if (top + needed > SIGNATURE_TOP - 20) {
            c.newPage();
            top = L;
        }

        // Left: KHQR card and payment method
        float payX = L;
        if (khqr) {
            khqrCard(c, doc, inv, khqrPayload, L, top);
            payX = L + 183.4f;
        }
        if (bank) {
            float y = top + 12;
            y += c.text("វិធីបង់ប្រាក់", PAY_TITLE_KH, payX, y, 18, Align.LEFT) + 4;
            y += c.text("Payment Method", MEDIUM_16, payX, y, 18, Align.LEFT) + 40;
            if (StringUtils.hasText(inv.getPaymentBankName())) {
                y += c.text("Bank name", LABEL_EN, payX, y) + 6;
                for (String line : c.wrap(inv.getPaymentBankName(), SEMIBOLD_16, 242)) {
                    y += c.text(line, SEMIBOLD_16, payX, y);
                }
                y += 16;
            }
            if (StringUtils.hasText(inv.getPaymentAccountNo())) {
                y += c.text("Billing Account no.", LABEL_EN, payX, y) + 6;
                y += c.text(inv.getPaymentAccountNo(), SEMIBOLD_16, payX, y);
                if (StringUtils.hasText(inv.getPaymentAccountName())) {
                    c.text(inv.getPaymentAccountName(), SEMIBOLD_16, payX, y);
                }
            }
        }

        totals(c, inv, L + 445.4f, top);

        if (verification) {
            verificationBlock(c, doc, inv, L + 749, top + 190);
        }

        float bottom = Math.max(top + blockHeight, verification ? top + 190 + 120 : 0);
        if (!note.isEmpty()) {
            float y = top + blockHeight + 20;
            float baseline = c.baseline("សម្គាល់", LABEL_KH, y);
            float w = c.textOnBaseline("សម្គាល់ ", LABEL_KH, L, baseline);
            c.textOnBaseline("/ Note", LABEL_EN, L + w, baseline);
            y += 23 + 10;
            for (String[] line : note) {
                if (!line[0].isEmpty()) {
                    c.text(line[0], NOTE_BODY, L + 10, y, 24, Align.LEFT);
                }
                c.text(line[1], NOTE_BODY, L + Float.parseFloat(line[2]), y, 24, Align.LEFT);
                y += 24;
            }
            bottom = Math.max(bottom, y + 20);
        }
        return bottom;
    }

    private List<String[]> noteLines(PdfCanvas c, String note) {
        List<String[]> out = new ArrayList<>();
        if (!StringUtils.hasText(note)) {
            return out;
        }
        for (String raw : note.strip().replace("\r\n", "\n").split("\n")) {
            boolean bullet = raw.startsWith("- ") || raw.startsWith("• ");
            String body = bullet ? raw.substring(2).strip() : raw.stripTrailing();
            float indent = bullet ? 25.5f : 0;
            List<String> wrapped = c.wrap(body, NOTE_BODY, 650 - indent);
            for (int i = 0; i < wrapped.size(); i++) {
                out.add(new String[]{bullet && i == 0 ? "•" : "", wrapped.get(i), String.valueOf(indent)});
            }
        }
        return out;
    }

    /** The red KHQR card: logo, payee, amount and the payment QR code. */
    private void khqrCard(PdfCanvas c, PDDocument doc, Invoice inv, String payload, float x, float top) throws IOException {
        c.roundRect(x, top, 163.4f, 254, 8, KHQR_RED, null, 0);
        c.image(PDImageXObject.createFromByteArray(doc, khqrLogo, "khqr"), x + 42.15f, top + 4, 79.11f, 33.59f);
        float cardX = x + 4, cardY = top + 41.6f;
        c.roundRect(cardX, cardY, 155.4f, 208.4f, 6, 0xFFFFFF, null, 0);
        String payee = StringUtils.hasText(inv.getPaymentAccountName()) ? inv.getPaymentAccountName() : nz(inv.getSellerName());
        String payeeLine = c.wrap(payee, SEMIBOLD_14, 143).stream().findFirst().orElse("");
        float y = cardY + 6;
        y += c.text(payeeLine, SEMIBOLD_14, cardX + 6, y) + 4;
        c.text(money(inv.getAmount(), inv.getCurrencyCode()), MEDIUM_16, cardX + 6, y);
        float qrSize = 143.4f;
        float qrX = cardX + 6, qrY = cardY + 57;
        c.qr(payload, qrX, qrY, qrSize, BLACK, com.google.zxing.qrcode.decoder.ErrorCorrectionLevel.H);
        // Currency badge in the middle, as on KHQR stickers (level H keeps the code readable under it)
        float cx = qrX + qrSize / 2, cy = qrY + qrSize / 2;
        c.roundRect(cx - 18, cy - 18, 36, 36, 18, WHITE, null, 0);
        c.roundRect(cx - 15, cy - 15, 30, 30, 15, BLACK, null, 0);
        String symbol = "KHR".equals(inv.getCurrencyCode()) ? "៛" : "$";
        float lh = c.lineHeight(KHQR_BADGE, symbol);
        c.text(symbol, KHQR_BADGE, cx, cy - lh / 2, lh, Align.CENTER);
    }

    private void totals(PdfCanvas c, Invoice inv, float x, float top) {
        String cur = inv.getCurrencyCode();
        String curKh = switch (cur) {
            case "USD" -> "ដុល្លារ";
            case "KHR" -> "រៀល";
            default -> cur;
        };
        BigDecimal vat = inv.getVatAmount() == null ? BigDecimal.ZERO : inv.getVatAmount();
        BigDecimal subtotal = subtotal(inv);
        String rate = vatPercent(inv, subtotal, vat);

        List<String[]> rows = new ArrayList<>();
        rows.add(new String[]{"សរុប (" + curKh + ") / Sub Total (" + cur + ")", money(subtotal, cur)});
        rows.add(new String[]{"អាករលើតម្លៃបន្ថែម " + khmerDigits(rate) + "% (" + curKh + ") / VAT" + rate + "% (" + cur + ")",
                money(vat, cur)});
        rows.add(new String[]{"សរុបរួម (" + curKh + ") / Grand Total (" + cur + ")", money(inv.getAmount(), cur)});
        boolean khrRow = "USD".equals(cur) && inv.getExchangeRate() != null;

        float y = top;
        for (int i = 0; i < rows.size(); i++) {
            c.text(rows.get(i)[0], TOTAL, x, y + 12, 18, Align.LEFT);
            c.text(rows.get(i)[1], TOTAL, R, y + 12, 18, Align.RIGHT);
            y += 42;
            if (i < rows.size() - 1 || khrRow) {
                c.line(x, y, R, y, 1, RULE);
            }
        }
        if (khrRow) {
            BigDecimal riel = inv.getAmount().multiply(inv.getExchangeRate()).setScale(0, RoundingMode.HALF_UP);
            String label = "សរុបរួម (រៀល) / Grand Total (KHR) ";
            c.text(label, TOTAL_BOLD, x, y + 12, 18, Align.LEFT);
            c.text(" អត្រាប្តូរប្រាក់ 1$ = " + grouped(inv.getExchangeRate()) + "៛", RATE,
                    x + c.width(label, TOTAL_BOLD), y + 12, 18, Align.LEFT);
            c.text("R" + grouped(riel), TOTAL_BOLD, R, y + 12, 18, Align.RIGHT);
        }
    }

    /** CamInv verification: QR of the verification link, "Powered By" logo and the e-invoice id. */
    private void verificationBlock(PdfCanvas c, PDDocument doc, Invoice inv, float x, float top) throws IOException {
        // Sent by the ERP, or built from the E-Invoice ID (app.caminv.verification-url-template)
        String link = verificationUrls.urlFor(inv);
        boolean hasLink = link != null;
        // Always a real QR code: the link, or else the invoice's key details as text
        c.qr(hasLink ? link : invoiceSummary(inv), x, top, 120, BLACK);
        c.line(x + 132, top, x + 132, top + 120, 1, COLUMN_RULE);
        float tx = x + 144;
        // VALID / PAID: validated by CamInvoice
        boolean verified = hasLink || inv.getStatus() != com.spring.app.enums.InvoiceStatus.IN_PROCESS;
        c.text(verified ? "Verified" : "Pending Verification", VERIFY_TITLE, tx, top + 8);
        c.text("Verification QR Code", VERIFY_SUB, tx, top + 30, 20, Align.LEFT);
        c.text("Powered By", VERIFY_POWERED, tx, top + 55);
        float w = c.width("Powered By", VERIFY_POWERED);
        c.image(PDImageXObject.createFromByteArray(doc, caminvLogo, "caminv"), tx + w + 5, top + 55.55f, 55, 15.91f);
        if (StringUtils.hasText(inv.getEinvoiceId())) {
            String id = c.wrap(inv.getEinvoiceId(), VERIFY_CODE, 156).stream().findFirst().orElse("");
            c.text(id, VERIFY_CODE, tx, top + 77);
        }
    }

    /** QR text when there is no verification link: who issued which invoice, when and for how much. */
    static String invoiceSummary(Invoice inv) {
        StringBuilder sb = new StringBuilder("Invoice No: ").append(nz(inv.getInvoiceNo()));
        if (StringUtils.hasText(inv.getEinvoiceId())) sb.append("\nE-Invoice ID: ").append(inv.getEinvoiceId());
        sb.append("\nSeller: ").append(nz(inv.getSellerName()));
        if (StringUtils.hasText(inv.getSellerTaxId())) sb.append("\nSeller TIN: ").append(inv.getSellerTaxId());
        if (inv.getInvoiceDate() != null) sb.append("\nDate: ").append(inv.getInvoiceDate());
        if (inv.getAmount() != null) {
            sb.append("\nTotal: ").append(inv.getAmount().toPlainString()).append(' ').append(nz(inv.getCurrencyCode()));
        }
        if (inv.getStatus() != null) sb.append("\nStatus: ").append(inv.getStatus());
        return sb.toString();
    }

    // -------------------------------------------------------------- signatures

    /** Signature lines at the bottom of the last page (a new page if the content reaches them). */
    private void signatures(PdfCanvas c, float contentBottom) {
        if (contentBottom > SIGNATURE_TOP - 10) {
            c.newPage();
        }
        float[] cols = {70, 70 + 535};
        String[][] labels = {{"ហត្ថលេខា និង ឈ្មោះអាជីវករ", "Customer's Signature & Name"},
                {"ហត្ថលេខា និង ឈ្មោះអ្នកលក់", "Seller's Signature & Name"}};
        for (int i = 0; i < 2; i++) {
            float x = cols[i];
            c.line(x, SIGNATURE_TOP, x + 475, SIGNATURE_TOP, 1, RULE);
            float y = SIGNATURE_TOP + 10;
            y += c.text(labels[i][0], SIGN_KH, x + 237.5f, y, 0, Align.CENTER) + 4;
            c.text(labels[i][1], LABEL_EN, x + 237.5f, y, 0, Align.CENTER);
        }
    }

    // ----------------------------------------------------------------- helpers

    private static BigDecimal subtotal(Invoice inv) {
        BigDecimal vat = inv.getVatAmount() == null ? BigDecimal.ZERO : inv.getVatAmount();
        return inv.getAmount().subtract(vat);
    }

    /** The VAT rate to print: the ERP's, else derived from the amounts and rounded. */
    private static String vatPercent(Invoice inv, BigDecimal subtotal, BigDecimal vat) {
        BigDecimal rate = inv.getVatRate();
        if (rate == null) {
            rate = subtotal.signum() == 0 ? BigDecimal.ZERO
                    : vat.multiply(BigDecimal.valueOf(100)).divide(subtotal, 0, RoundingMode.HALF_UP);
        }
        return rate.stripTrailingZeros().toPlainString();
    }

    static String money(BigDecimal amount, String currency) {
        if (amount == null) {
            return "-";
        }
        return switch (currency) {
            case "USD" -> "$" + decimal(amount, 2);
            case "KHR" -> "R" + grouped(amount.setScale(0, RoundingMode.HALF_UP));
            default -> currency + " " + decimal(amount, 2);
        };
    }

    /** Grouped with at least {@code min} decimals, keeping up to 4 that are not zero. */
    private static String decimal(BigDecimal value, int min) {
        DecimalFormat f = new DecimalFormat("#,##0.00##", DecimalFormatSymbols.getInstance(Locale.ROOT));
        f.setMinimumFractionDigits(min);
        return f.format(value);
    }

    private static String grouped(BigDecimal value) {
        DecimalFormat f = new DecimalFormat("#,##0.####", DecimalFormatSymbols.getInstance(Locale.ROOT));
        return f.format(value);
    }

    private static String quantity(BigDecimal q) {
        return q.stripTrailingZeros().toPlainString();
    }

    private static String khmerDigits(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (char ch : s.toCharArray()) {
            sb.append(ch >= '0' && ch <= '9' ? KHMER_DIGITS[ch - '0'] : ch);
        }
        return sb.toString();
    }

    private static String nz(String value) {
        return StringUtils.hasText(value) ? value : "-";
    }

    private static byte[] resource(String path) {
        try (InputStream in = new ClassPathResource(path).getInputStream()) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot load " + path, e);
        }
    }
}
