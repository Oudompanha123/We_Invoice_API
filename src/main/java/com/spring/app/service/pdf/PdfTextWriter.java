package com.spring.app.service.pdf;

import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.common.PDStream;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;

import java.awt.Font;
import java.awt.font.FontRenderContext;
import java.awt.font.GlyphVector;
import java.awt.geom.Point2D;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Draws mixed Latin / Khmer text into one PDF document.
 *
 * <p>Latin and other text uses the PDF standard Helvetica (characters it lacks become "?").
 * Khmer runs are shaped by Java's text layout (HarfBuzz), which applies the font's reordering and
 * subscript rules, and the resulting glyphs are placed one by one in an embedded Noto Sans Khmer.
 * Each Khmer run carries ActualText, so the PDF copies and searches as the original text.
 *
 * <p>PDFBox shows text only by character, which cannot express shaped Khmer, so the glyphs go
 * into a second content stream written here (glyph ID = code with a whole, Identity-encoded
 * Type0 font) and attached to the page by {@link #finishPage}. One writer per page.
 */
class PdfTextWriter {

    enum Style { REGULAR, BOLD }

    private static final float EM = 1000f;
    private static final FontRenderContext FRC = new FontRenderContext(null, false, true);

    private final PDDocument document;
    private final PDPage page;
    private final ByteArrayOutputStream glyphLayer = new ByteArrayOutputStream();
    private final KhmerFonts khmerFonts;
    private final Map<Style, PDType1Font> latin = new EnumMap<>(Style.class);
    private final Map<Style, PDType0Font> khmerEmbedded = new EnumMap<>(Style.class);

    PdfTextWriter(PDDocument document, PDPage page, KhmerFonts khmerFonts) {
        this.document = document;
        this.page = page;
        this.khmerFonts = khmerFonts;
        latin.put(Style.REGULAR, new PDType1Font(Standard14Fonts.FontName.HELVETICA));
        latin.put(Style.BOLD, new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD));
    }

    float width(Style style, float size, String text) throws IOException {
        float w = 0;
        for (Run run : runs(text)) {
            w += run.khmer ? shape(style, run.text).advance * size / EM
                    : latin.get(style).getStringWidth(printable(latin.get(style), run.text)) / EM * size;
        }
        return w;
    }

    void draw(PDPageContentStream cs, Style style, float size, float x, float y, String text) throws IOException {
        float pen = x;
        for (Run run : runs(text)) {
            if (run.khmer) {
                pen += drawKhmer(style, size, pen, y, run.text);
            } else {
                PDType1Font font = latin.get(style);
                String s = printable(font, run.text);
                cs.beginText();
                cs.setFont(font, size);
                cs.newLineAtOffset(pen, y);
                cs.showText(s);
                cs.endText();
                pen += font.getStringWidth(s) / EM * size;
            }
        }
    }

    void drawRight(PDPageContentStream cs, Style style, float size, float right, float y, String text) throws IOException {
        draw(cs, style, size, right - width(style, size, text), y, text);
    }

    /** Adds the Khmer glyph layer to the page. Call after the page's own content stream is closed. */
    void finishPage() throws IOException {
        if (glyphLayer.size() == 0) {
            return;
        }
        PDStream layer = new PDStream(document);
        try (OutputStream out = layer.createOutputStream(COSName.FLATE_DECODE)) {
            out.write("q\n".getBytes(StandardCharsets.US_ASCII));
            glyphLayer.writeTo(out);
            out.write("Q\n".getBytes(StandardCharsets.US_ASCII));
        }
        List<PDStream> streams = new ArrayList<>();
        page.getContentStreams().forEachRemaining(streams::add);
        streams.add(layer);
        page.setContents(streams);
    }

    private float drawKhmer(Style style, float size, float x, float y, String text) throws IOException {
        Shaped shaped = shape(style, text);
        PDType0Font font = khmerEmbedded.get(style);
        if (font == null) {
            // Embedded whole (not subset): shaped glyphs such as subscript forms have no character
            // of their own, and glyph IDs must stay as in the font file.
            font = PDType0Font.load(document, new ByteArrayInputStream(khmerFonts.bytes(style)), false);
            khmerEmbedded.put(style, font);
        }
        PDResources resources = page.getResources();
        if (resources == null) {
            resources = new PDResources();
            page.setResources(resources);
        }
        COSName fontName = resources.add(font);

        StringBuilder ops = new StringBuilder();
        // ActualText: copying or searching these glyphs gives the original characters
        ops.append("/Span <</ActualText <FEFF");
        for (char ch : text.toCharArray()) {
            ops.append(String.format("%04X", (int) ch));
        }
        ops.append(">>> BDC\nBT\n/").append(fontName.getName()).append(' ').append(num(size)).append(" Tf\n");
        for (int i = 0; i < shaped.glyphs.length; i++) {
            float gx = x + shaped.x[i] * size / EM;
            float gy = y - shaped.y[i] * size / EM; // Java's y grows downwards
            ops.append("1 0 0 1 ").append(num(gx)).append(' ').append(num(gy)).append(" Tm ")
                    .append(String.format("<%04X>", shaped.glyphs[i])).append(" Tj\n");
        }
        ops.append("ET\nEMC\n");
        glyphLayer.writeBytes(ops.toString().getBytes(StandardCharsets.US_ASCII));
        return shaped.advance * size / EM;
    }

    private static String num(float v) {
        return String.format(Locale.ROOT, "%.3f", v);
    }

    private record Shaped(int[] glyphs, float[] x, float[] y, float advance) {
    }

    private Shaped shape(Style style, String text) {
        Font font = khmerFonts.awt(style).deriveFont(EM);
        char[] chars = text.toCharArray();
        GlyphVector gv = font.layoutGlyphVector(FRC, chars, 0, chars.length, Font.LAYOUT_LEFT_TO_RIGHT);
        int numGlyphs = font.getNumGlyphs();
        int n = gv.getNumGlyphs();
        int[] glyphs = new int[n];
        float[] xs = new float[n];
        float[] ys = new float[n];
        int count = 0;
        for (int i = 0; i < n; i++) {
            int code = gv.getGlyphCode(i);
            if (code <= 0 || code >= numGlyphs) {
                continue; // invisible (zero-width joiners) or missing
            }
            Point2D p = gv.getGlyphPosition(i);
            glyphs[count] = code;
            xs[count] = (float) p.getX();
            ys[count] = (float) p.getY();
            count++;
        }
        float advance = (float) gv.getGlyphPosition(n).getX();
        return new Shaped(java.util.Arrays.copyOf(glyphs, count), java.util.Arrays.copyOf(xs, count),
                java.util.Arrays.copyOf(ys, count), advance);
    }

    record Run(String text, boolean khmer) {
    }

    /** Splits text into Khmer and non-Khmer runs. Line breaks and tabs become spaces. */
    static List<Run> runs(String text) {
        List<Run> runs = new ArrayList<>();
        if (text == null || text.isEmpty()) {
            return runs;
        }
        StringBuilder current = new StringBuilder();
        Boolean currentKhmer = null;
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            i += Character.charCount(cp);
            if (cp == '\n' || cp == '\r' || cp == '\t') {
                cp = ' ';
            }
            // Joiners stick to the run they are in
            boolean khmer = isKhmer(cp) || (isJoiner(cp) && Boolean.TRUE.equals(currentKhmer));
            if (currentKhmer != null && khmer != currentKhmer) {
                runs.add(new Run(current.toString(), currentKhmer));
                current.setLength(0);
            }
            current.appendCodePoint(cp);
            currentKhmer = khmer;
        }
        runs.add(new Run(current.toString(), currentKhmer));
        return runs;
    }

    static boolean isKhmer(int cp) {
        return (cp >= 0x1780 && cp <= 0x17FF) || (cp >= 0x19E0 && cp <= 0x19FF);
    }

    private static boolean isJoiner(int cp) {
        return cp >= 0x200B && cp <= 0x200D;
    }

    /** Characters Helvetica cannot draw become "?" instead of failing the whole PDF. */
    private static String printable(PDType1Font font, String value) {
        StringBuilder sb = new StringBuilder(value.length());
        value.codePoints().forEach(cp -> {
            String ch = new String(Character.toChars(cp));
            if (isJoiner(cp)) {
                return;
            }
            try {
                font.encode(ch);
                sb.append(ch);
            } catch (IllegalArgumentException | IOException e) {
                sb.append('?');
            }
        });
        return sb.toString();
    }
}
