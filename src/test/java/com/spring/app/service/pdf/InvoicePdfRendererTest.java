package com.spring.app.service.pdf;

import com.spring.app.domain.erp.ErpSystem;
import com.spring.app.domain.invoice.Invoice;
import com.spring.app.domain.invoice.InvoiceLine;
import com.spring.app.enums.InvoiceStatus;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class InvoicePdfRendererTest {

    private static final Path PREVIEW = Path.of("build", "pdf-preview");

    private final InvoicePdfRenderer renderer = new InvoicePdfRenderer(new FontLibrary(), new com.spring.app.service.khqr.KhqrService(),
            new com.spring.app.service.caminv.VerificationUrlService(
                    new com.spring.app.config.CamInvProperties("https://verify.caminv.example/invoice/{einvoice_id}")));

    private static InvoiceLine line(String description, String qty, String unit, String amount) {
        return InvoiceLine.builder().description(description).quantity(new BigDecimal(qty))
                .unitPrice(new BigDecimal(unit)).discount(BigDecimal.ZERO).amount(new BigDecimal(amount)).build();
    }

    /** The sample data of the Figma "Sample Invoice_Template". */
    static Invoice figmaSample() {
        Invoice inv = Invoice.builder()
                .erpSystem(ErpSystem.builder().systemName("WABOOKS").companyName("x").vatTin("L000-000000000").build())
                .invoiceNo("AB2024030011")
                .einvoiceId("1ya21us3dh2xususdhj3")
                .invoiceDate(LocalDate.of(2024, 3, 14))
                .issueDateTime(LocalDateTime.of(2024, 3, 14, 9, 0))
                .dueDateTime(LocalDateTime.of(2024, 3, 14, 23, 59))
                .sellerName("CAMBODIAN SECURITY COPS CO., LTD")
                .sellerNameKh("ខេមបូឌាន ស៊ីឃ្យូរឹធី ខប")
                .sellerTaxId("L000-000000000")
                .sellerAddressKh("ផ្ទះលេខ 705 TK24   ផ្លូវ 315 សង្កាត់ បឹងកក់ទី 2 ខណ្ឌ ទួលគោក រាជធានីភ្នំពេញ")
                .sellerAddress("#705 TK24, St.315, Sangkat Boeng kok 2, Khan Toulkork, Phnom Penh, Cambodia")
                .sellerPhone("85523969097")
                .customerName("K.O.S.I.G.N CAMBODIA Investment Co.,Ltd")
                .customerNameKh("ខេ.អូ.អេស.អាយ.ជី.អិន (ខេមបូឌា) អ៊ិនវេសមេន")
                .customerAddressKh("អគារលេខ សេ១៦៨ ជាន់ទី២ (Unit C&D) មហាវិថីសហព័ន្ធរុស្ស៊ (#110)")
                .customerAddress("Russian Federation Blvd. (#110, Sangkat Toeuk Thla")
                .customerPhone("85593943934")
                .customerTaxId("L000-000000000")
                .amount(new BigDecimal("1922.34"))
                .vatAmount(new BigDecimal("174.76"))
                .currencyCode("USD")
                .exchangeRate(new BigDecimal("4090"))
                .status(InvoiceStatus.values()[0])
                .paymentBankName("Phnom Penh Commercial Bank")
                .paymentAccountNo("0-000-0000000-0")
                .paymentAccountName("Krong Kampuchea")
                .khqr("00020101021229180014krong@ppcb5204599953038405405"
                        + "44.905802KH5915Krong Kampuchea6010Phnom Penh6304ABCD")
                .verificationUrl("https://verify.e-invoice.gov.kh/1ya21us3dh2xususdhj3")
                .note("- Team Leader = $310/month (12hours)\n"
                        + "- Ordinary Guard (Male) = $290/month (12hours)\n"
                        + "      * A Shift - 06 : 00 ~ 18 : 00 (12 hours) | * C Shift - 06 : 00 ~ 18 : 00 (12 hours)")
                .build();
        inv.replaceLines(new ArrayList<>(List.of(
                line("A Shift / វេនថ្ងៃ\n- Ordinary Guard (Male)", "4", "9.35", "1160.00"),
                line("C Shift / វេនយប់\n- Ordinary Guard (Male)\n"
                        + "      *Service overtime on May, 2023 =30hours ($1.5/hour) =$45.00\n"
                        + "      *Cut Payment on Sunday (May-2024)", "2", "9.35", "625.00"),
                line("Ordinary Guard (Female)", "1", "9.35", "37.42"))));
        return inv;
    }

    private static List<String> fontNames(PDDocument doc, int page) throws IOException {
        List<String> names = new ArrayList<>();
        PDResources resources = doc.getPage(page).getResources();
        for (COSName name : resources.getFontNames()) {
            names.add(resources.getFont(name).getName());
        }
        return names;
    }

    private static void preview(String name, byte[] pdf) throws IOException {
        Files.createDirectories(PREVIEW);
        Files.write(PREVIEW.resolve(name + ".pdf"), pdf);
        try (PDDocument doc = Loader.loadPDF(pdf)) {
            for (int i = 0; i < doc.getNumberOfPages(); i++) {
                ImageIO.write(new PDFRenderer(doc).renderImageWithDPI(i, 140), "png",
                        PREVIEW.resolve(name + "-p" + (i + 1) + ".png").toFile());
            }
        }
    }

    @Test
    void rendersTheFigmaSampleOnOnePageWithSubsetFonts() throws IOException {
        byte[] pdf = renderer.render(figmaSample());
        preview("tax-invoice", pdf);

        assertThat(new String(pdf, 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
        try (PDDocument doc = Loader.loadPDF(pdf)) {
            assertThat(doc.getNumberOfPages()).isEqualTo(1);
            assertThat(fontNames(doc, 0)).anyMatch(n -> n.contains("Inter")).anyMatch(n -> n.contains("NotoSerifKhmer"));
            String content = new String(doc.getPage(0).getContents().readAllBytes(), StandardCharsets.ISO_8859_1);
            assertThat(content).contains("/ActualText");
        }
        // Subsetting keeps the file small despite 9 font files of ~150-420 KB
        assertThat(pdf.length).isLessThan(250_000);
    }

    @Test
    void khqrIsGeneratedFromTheBakongAccountWhenTheErpSendsNone() throws Exception {
        Invoice inv = figmaSample();
        inv.setKhqr(null);
        inv.setBakongAccountId("krong@ppcb");
        inv.setCreatedAt(java.time.Instant.parse("2024-03-14T09:00:00Z")); // fixes the code's timestamp
        String expected = new com.spring.app.service.khqr.KhqrService().payloadFor(inv);
        assertThat(com.spring.app.service.khqr.KhqrGenerator.hasValidCrc(expected)).isTrue();
        assertThat(expected).contains("krong@ppcb").contains("1922.34").contains(inv.getInvoiceNo());

        assertThat(decodeQrCodes(renderer.render(inv))).contains(expected);
    }

    private static java.util.List<String> decodeQrCodes(byte[] pdf) throws Exception {
        java.awt.image.BufferedImage page;
        try (PDDocument doc = Loader.loadPDF(pdf)) {
            page = new PDFRenderer(doc).renderImageWithDPI(0, 300);
        }
        int w = page.getWidth(), h = page.getHeight();
        int[] pixels = page.getRGB(0, 0, w, h, null, 0, w);
        var bitmap = new com.google.zxing.BinaryBitmap(new com.google.zxing.common.HybridBinarizer(
                new com.google.zxing.RGBLuminanceSource(w, h, pixels)));
        var found = new com.google.zxing.multi.qrcode.QRCodeMultiReader().decodeMultiple(bitmap,
                java.util.Map.of(com.google.zxing.DecodeHintType.TRY_HARDER, true));
        java.util.List<String> texts = java.util.Arrays.stream(found).map(com.google.zxing.Result::getText).toList();
        return texts;
    }

    @Test
    void verificationLinkIsBuiltFromTheEinvoiceIdWhenTheErpSendsNone() throws Exception {
        Invoice inv = figmaSample();
        inv.setVerificationUrl(null);
        inv.setEinvoiceId("EI-AAA 001");
        assertThat(decodeQrCodes(renderer.render(inv)))
                .contains("https://verify.caminv.example/invoice/EI-AAA%20001");
    }

    @Test
    void verificationQrHoldsTheInvoiceDetailsWhenThereIsNoLink() throws Exception {
        Invoice inv = figmaSample();
        inv.setVerificationUrl(null);
        inv.setEinvoiceId(null);
        String expected = InvoicePdfRenderer.invoiceSummary(inv);
        assertThat(expected).contains("Invoice No: " + inv.getInvoiceNo()).contains("Total: ");
        assertThat(decodeQrCodes(renderer.render(inv))).contains(expected);
    }

    @Test
    void bothQrCodesStillScanWithTheKhqrCurrencyBadge() throws Exception {
        Invoice sample = figmaSample();
        byte[] pdf = renderer.render(sample);
        java.awt.image.BufferedImage page;
        try (PDDocument doc = Loader.loadPDF(pdf)) {
            page = new PDFRenderer(doc).renderImageWithDPI(0, 200);
        }
        int w = page.getWidth(), h = page.getHeight();
        int[] pixels = page.getRGB(0, 0, w, h, null, 0, w);
        var bitmap = new com.google.zxing.BinaryBitmap(new com.google.zxing.common.HybridBinarizer(
                new com.google.zxing.RGBLuminanceSource(w, h, pixels)));
        var found = new com.google.zxing.multi.qrcode.QRCodeMultiReader().decodeMultiple(bitmap,
                java.util.Map.of(com.google.zxing.DecodeHintType.TRY_HARDER, true));
        assertThat(java.util.Arrays.stream(found).map(com.google.zxing.Result::getText))
                .containsExactlyInAnyOrder(sample.getKhqr(), sample.getVerificationUrl());
    }

    @Test
    void minimalInvoiceStillRenders() throws IOException {
        Invoice inv = Invoice.builder()
                .erpSystem(ErpSystem.builder().systemName("Odoo").build())
                .invoiceNo("INV-1").invoiceDate(LocalDate.of(2026, 12, 22))
                .sellerName("Acme Trading Co., Ltd.").customerName("Sok Dara")
                .amount(new BigDecimal("110")).vatAmount(new BigDecimal("10")).currencyCode("KHR")
                .status(InvoiceStatus.values()[0]).build();
        byte[] pdf = renderer.render(inv);
        preview("tax-invoice-minimal", pdf);
        try (PDDocument doc = Loader.loadPDF(pdf)) {
            assertThat(doc.getNumberOfPages()).isEqualTo(1);
        }
    }

    @Test
    void longItemListsContinueOnANewPage() throws IOException {
        Invoice inv = figmaSample();
        List<InvoiceLine> many = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            many.add(line("Item " + (i + 1) + " / ទំនិញ\n- detail line", "1", "1.00", "1.00"));
        }
        inv.replaceLines(many);
        byte[] pdf = renderer.render(inv);
        preview("tax-invoice-long", pdf);
        try (PDDocument doc = Loader.loadPDF(pdf)) {
            assertThat(doc.getNumberOfPages()).isGreaterThan(1);
        }
    }
}
