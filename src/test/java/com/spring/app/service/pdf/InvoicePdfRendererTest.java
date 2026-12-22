package com.spring.app.service.pdf;

import com.spring.app.domain.erp.ErpSystem;
import com.spring.app.domain.invoice.Invoice;
import com.spring.app.enums.InvoiceStatus;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.font.PDFont;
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

    private final InvoicePdfRenderer renderer = new InvoicePdfRenderer(new KhmerFonts());

    private static Invoice invoice(String erpName, String seller, String customer, String note) {
        ErpSystem erp = ErpSystem.builder().systemName(erpName).companyName("x").vatTin("K001").build();
        return Invoice.builder()
                .erpSystem(erp)
                .invoiceNo("INV-KH-001")
                .einvoiceId("EI-0001")
                .invoiceDate(LocalDate.of(2026, 12, 22))
                .issueDateTime(LocalDateTime.of(2026, 12, 22, 9, 30))
                .sellerName(seller)
                .sellerTaxId("K001-901234567")
                .customerName(customer)
                .customerTaxId("K002-112233445")
                .amount(new BigDecimal("440000"))
                .vatAmount(new BigDecimal("40000"))
                .currencyCode("KHR")
                .status(InvoiceStatus.values()[0])
                .note(note)
                .build();
    }

    private static List<String> fontNames(PDDocument doc) throws IOException {
        List<String> names = new ArrayList<>();
        PDResources resources = doc.getPage(0).getResources();
        for (COSName name : resources.getFontNames()) {
            PDFont font = resources.getFont(name);
            names.add(font.getName());
        }
        return names;
    }

    private static void preview(String name, byte[] pdf) throws IOException {
        Files.createDirectories(PREVIEW);
        Files.write(PREVIEW.resolve(name + ".pdf"), pdf);
        try (PDDocument doc = Loader.loadPDF(pdf)) {
            ImageIO.write(new PDFRenderer(doc).renderImageWithDPI(0, 110), "png", PREVIEW.resolve(name + ".png").toFile());
        }
    }

    @Test
    void khmerTextIsDrawnWithTheEmbeddedKhmerFont() throws IOException {
        byte[] pdf = renderer.render(invoice("ERP ខ្មែរ",
                "ក្រុមហ៊ុន ពាណិជ្ជកម្ម ខ្មែរ ឯ.ក",
                "សុខ ដារ៉ា (Sok Dara)",
                "Payment for សេវាកម្ម ថែទាំ ខែធ្នូ ឆ្នាំ២០២៦"));
        preview("invoice-khmer", pdf);

        assertThat(new String(pdf, 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
        try (PDDocument doc = Loader.loadPDF(pdf)) {
            assertThat(fontNames(doc)).anyMatch(n -> n.contains("NotoSansKhmer"));
            // Every Khmer run is tagged with its original text for copy and search
            String content = new String(doc.getPage(0).getContents().readAllBytes(), StandardCharsets.ISO_8859_1);
            assertThat(content).contains("/ActualText");
            // No fallback question marks: the Latin parts were the only Helvetica text
            assertThat(content).doesNotContain("(?");
        }
    }

    @Test
    void latinOnlyInvoicesDoNotEmbedTheKhmerFont() throws IOException {
        byte[] pdf = renderer.render(invoice("Odoo", "Acme Trading Co., Ltd.", "Sok Dara", null));
        preview("invoice-latin", pdf);
        try (PDDocument doc = Loader.loadPDF(pdf)) {
            assertThat(fontNames(doc)).noneMatch(n -> n.contains("NotoSansKhmer"));
        }
        assertThat(pdf.length).isLessThan(20_000);
    }

    @Test
    void splitsTextIntoKhmerAndOtherRuns() {
        assertThat(PdfTextWriter.runs("Pay សេវា (Dec)"))
                .extracting(Object::toString)
                .containsExactly("Run[text=Pay , khmer=false]", "Run[text=សេវា, khmer=true]", "Run[text= (Dec), khmer=false]");
    }
}
