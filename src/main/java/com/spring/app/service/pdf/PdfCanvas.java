package com.spring.app.service.pdf;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import com.spring.app.service.pdf.FontLibrary.Face;
import org.apache.fontbox.ttf.TTFParser;
import org.apache.fontbox.ttf.TTFSubsetter;
import org.apache.fontbox.ttf.TrueTypeFont;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.io.RandomAccessReadBuffer;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.common.PDStream;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;

import java.awt.Font;
import java.awt.font.GlyphVector;
import java.awt.geom.Point2D;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.BreakIterator;
import java.util.*;

/**
 * A4 pages drawn in the coordinates of the Figma template: 1150 x 1626 px, origin top-left.
 *
 * <p>All text is shaped by Java's text layout (HarfBuzz) and placed glyph by glyph, which is what
 * Khmer needs (reordered vowels, stacked subscript consonants) and what PDFBox cannot do itself.
 * Khmer and other text are split into runs with their own font. When the document is finished
 * every font is subset to the glyphs used, glyph IDs are renumbered to the subset and the pages
 * are written. Each run carries ActualText, so the PDF copies and searches as the original text.
 */
final class PdfCanvas {

    static final float PAGE_WIDTH = 1150;
    static final float PAGE_HEIGHT = 1626;
    static final int INK = 0x1B1B1B;

    /** A text style: the Latin and the Khmer face used together, at one size in px. */
    record Style(Face latin, Face khmer, float size, int rgb) {
        Style(Face latin, Face khmer, float size) {
            this(latin, khmer, size, INK);
        }

        Style withColor(int color) {
            return new Style(latin, khmer, size, color);
        }
    }

    enum Align { LEFT, RIGHT, CENTER }

    private record GlyphRun(Face face, float sizePt, int[] glyphs, float[] x, float[] y, String text, int rgb) {
    }

    private record Shaped(Face face, int[] glyphs, float[] x, float[] y, float advance, String text) {
    }

    private static final class Page {
        final PDPage pdPage;
        final List<Object> ops = new ArrayList<>(); // String (raw operators) or GlyphRun

        Page(PDPage pdPage) {
            this.pdPage = pdPage;
        }
    }

    private final PDDocument document;
    private final FontLibrary fonts;
    private final float scale;
    private final float pageHeightPt;
    private final List<Page> pages = new ArrayList<>();
    private final Map<Face, Set<Integer>> usedGlyphs = new EnumMap<>(Face.class);
    private final Map<Face, Set<Integer>> usedChars = new EnumMap<>(Face.class);
    private Page page;

    PdfCanvas(PDDocument document, FontLibrary fonts) {
        this.document = document;
        this.fonts = fonts;
        this.scale = PDRectangle.A4.getWidth() / PAGE_WIDTH;
        this.pageHeightPt = PDRectangle.A4.getHeight();
        newPage();
    }

    void newPage() {
        PDPage pdPage = new PDPage(PDRectangle.A4);
        pdPage.setResources(new PDResources());
        document.addPage(pdPage);
        page = new Page(pdPage);
        pages.add(page);
    }

    // ------------------------------------------------------------------ text

    /** Height of one line at the fonts' natural ("normal") line height. */
    float lineHeight(Style style, String text) {
        return metrics(style, text).lineHeight() * style.size();
    }

    float width(String text, Style style) {
        float w = 0;
        for (Shaped s : shape(text, style)) {
            w += s.advance() * style.size() / 1000f;
        }
        return w;
    }

    /**
     * Draws one line whose line box starts at {@code top} and is {@code lineHeight} tall
     * (0 = the fonts' normal line height), aligned against {@code x}. Returns the line height used.
     */
    float text(String text, Style style, float x, float top, float lineHeight, Align align) {
        if (text == null || text.isEmpty()) {
            return lineHeight > 0 ? lineHeight : lineHeight(style, "");
        }
        FontLibrary.Metrics m = metrics(style, text);
        float natural = m.lineHeight() * style.size();
        float lh = lineHeight > 0 ? lineHeight : natural;
        float baseline = top + (lh - natural) / 2 + m.ascent() * style.size();

        List<Shaped> runs = shape(text, style);
        float total = 0;
        for (Shaped s : runs) {
            total += s.advance() * style.size() / 1000f;
        }
        float pen = switch (align) {
            case LEFT -> x;
            case RIGHT -> x - total;
            case CENTER -> x - total / 2;
        };
        for (Shaped s : runs) {
            emit(s, style, pen, baseline);
            pen += s.advance() * style.size() / 1000f;
        }
        return lh;
    }

    float text(String text, Style style, float x, float top) {
        return text(text, style, x, top, 0, Align.LEFT);
    }

    /** The baseline of a line box starting at {@code top} with the fonts' normal line height. */
    float baseline(String text, Style style, float top) {
        return top + metrics(style, text).ascent() * style.size();
    }

    /** Draws text on a given baseline (to line up text of different sizes); returns its width. */
    float textOnBaseline(String text, Style style, float x, float baseline) {
        float pen = x;
        for (Shaped s : shape(text, style)) {
            emit(s, style, pen, baseline);
            pen += s.advance() * style.size() / 1000f;
        }
        return pen - x;
    }

    /**
     * Breaks text into lines that fit {@code maxWidth}: at line breaks in the text, then between
     * words, then (for a word wider than the line) between characters. Leading spaces are kept.
     */
    List<String> wrap(String text, Style style, float maxWidth) {
        List<String> lines = new ArrayList<>();
        if (text == null) {
            return lines;
        }
        for (String paragraph : text.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1)) {
            if (width(paragraph, style) <= maxWidth) {
                lines.add(paragraph);
                continue;
            }
            BreakIterator words = BreakIterator.getLineInstance(new Locale("km"));
            words.setText(paragraph);
            StringBuilder line = new StringBuilder();
            int start = words.first();
            for (int end = words.next(); end != BreakIterator.DONE; start = end, end = words.next()) {
                String word = paragraph.substring(start, end);
                String candidate = line + word;
                if (width(candidate.stripTrailing(), style) <= maxWidth) {
                    line.append(word);
                    continue;
                }
                if (!line.isEmpty()) {
                    lines.add(line.toString().stripTrailing());
                    line.setLength(0);
                }
                if (width(word.stripTrailing(), style) <= maxWidth) {
                    line.append(word);
                } else {
                    // A word wider than the line: break between characters
                    BreakIterator chars = BreakIterator.getCharacterInstance();
                    chars.setText(word);
                    int cs = chars.first();
                    for (int ce = chars.next(); ce != BreakIterator.DONE; cs = ce, ce = chars.next()) {
                        String ch = word.substring(cs, ce);
                        if (!line.isEmpty() && width(line + ch, style) > maxWidth) {
                            lines.add(line.toString());
                            line.setLength(0);
                        }
                        line.append(ch);
                    }
                }
            }
            if (!line.isEmpty()) {
                lines.add(line.toString().stripTrailing());
            }
        }
        return lines;
    }

    private FontLibrary.Metrics metrics(Style style, String text) {
        FontLibrary.Metrics latin = fonts.metrics(style.latin());
        if (text == null || text.codePoints().noneMatch(PdfCanvas::isKhmer)) {
            return latin;
        }
        FontLibrary.Metrics khmer = fonts.metrics(style.khmer());
        return new FontLibrary.Metrics(Math.max(latin.ascent(), khmer.ascent()),
                Math.max(latin.descent(), khmer.descent()));
    }

    private List<Shaped> shape(String text, Style style) {
        List<Shaped> out = new ArrayList<>();
        if (text == null || text.isEmpty()) {
            return out;
        }
        StringBuilder run = new StringBuilder();
        Boolean runKhmer = null;
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            i += Character.charCount(cp);
            if (cp == '\t' || cp == '\n' || cp == '\r') {
                cp = ' ';
            }
            boolean khmer = isKhmer(cp) || (isJoiner(cp) && Boolean.TRUE.equals(runKhmer));
            if (runKhmer != null && khmer != runKhmer) {
                out.add(shapeRun(run.toString(), runKhmer ? style.khmer() : style.latin()));
                run.setLength(0);
            }
            run.appendCodePoint(cp);
            runKhmer = khmer;
        }
        out.add(shapeRun(run.toString(), runKhmer ? style.khmer() : style.latin()));
        return out;
    }

    private Shaped shapeRun(String text, Face face) {
        Font font = fonts.awt(face);
        // Characters the face lacks (and joiners outside Khmer) would draw as boxes
        StringBuilder clean = new StringBuilder(text.length());
        text.codePoints().forEach(cp -> {
            if (isJoiner(cp) && !isKhmerFace(face)) {
                return;
            }
            clean.appendCodePoint(font.canDisplay(cp) || isJoiner(cp) ? cp : '?');
        });
        char[] chars = clean.toString().toCharArray();
        GlyphVector gv = font.layoutGlyphVector(FontLibrary.frc(), chars, 0, chars.length, Font.LAYOUT_LEFT_TO_RIGHT);
        int numGlyphs = font.getNumGlyphs();
        int n = gv.getNumGlyphs();
        int[] glyphs = new int[n];
        float[] xs = new float[n];
        float[] ys = new float[n];
        int count = 0;
        for (int i = 0; i < n; i++) {
            int code = gv.getGlyphCode(i);
            if (code <= 0 || code >= numGlyphs) {
                continue; // invisible (joiners) or missing
            }
            Point2D p = gv.getGlyphPosition(i);
            glyphs[count] = code;
            xs[count] = (float) p.getX();
            ys[count] = (float) p.getY();
            count++;
        }
        float advance = (float) gv.getGlyphPosition(n).getX();
        return new Shaped(face, Arrays.copyOf(glyphs, count), Arrays.copyOf(xs, count), Arrays.copyOf(ys, count),
                advance, clean.toString());
    }

    private void emit(Shaped s, Style style, float x, float baseline) {
        if (s.glyphs().length == 0) {
            return;
        }
        float sizePt = style.size() * scale;
        float[] px = new float[s.glyphs().length];
        float[] py = new float[s.glyphs().length];
        for (int i = 0; i < px.length; i++) {
            px[i] = (x + s.x()[i] * style.size() / 1000f) * scale;
            py[i] = pageHeightPt - (baseline + s.y()[i] * style.size() / 1000f) * scale; // awt y grows downwards
        }
        page.ops.add(new GlyphRun(s.face(), sizePt, s.glyphs(), px, py, s.text(), style.rgb()));
        Set<Integer> glyphSet = usedGlyphs.computeIfAbsent(s.face(), f -> new HashSet<>());
        for (int g : s.glyphs()) {
            glyphSet.add(g);
        }
        Set<Integer> charSet = usedChars.computeIfAbsent(s.face(), f -> new HashSet<>());
        s.text().codePoints().forEach(charSet::add);
    }

    static boolean isKhmer(int cp) {
        return (cp >= 0x1780 && cp <= 0x17FF) || (cp >= 0x19E0 && cp <= 0x19FF);
    }

    private static boolean isJoiner(int cp) {
        return cp >= 0x200B && cp <= 0x200D;
    }

    private static boolean isKhmerFace(Face face) {
        return face.name().startsWith("KHMER");
    }

    // -------------------------------------------------------------- graphics

    void line(float x1, float y1, float x2, float y2, float widthPx, int rgb) {
        raw(color(rgb, true) + num(widthPx * scale) + " w " + pt(x1, y1) + " m " + pt(x2, y2) + " l S\n");
    }

    void fillRect(float x, float top, float w, float h, int rgb) {
        raw(color(rgb, false) + num(x * scale) + ' ' + num(pageHeightPt - (top + h) * scale) + ' '
                + num(w * scale) + ' ' + num(h * scale) + " re f\n");
    }

    void roundRect(float x, float top, float w, float h, float r, Integer fill, Integer stroke, float strokePx) {
        StringBuilder sb = new StringBuilder();
        if (fill != null) sb.append(color(fill, false));
        if (stroke != null) sb.append(color(stroke, true)).append(num(strokePx * scale)).append(" w ");
        float k = 0.5523f * r;
        float l = x, t = top, rt = x + w, b = top + h;
        sb.append(pt(l + r, t)).append(" m ")
                .append(pt(rt - r, t)).append(" l ")
                .append(pt(rt - r + k, t)).append(' ').append(pt(rt, t + r - k)).append(' ').append(pt(rt, t + r)).append(" c ")
                .append(pt(rt, b - r)).append(" l ")
                .append(pt(rt, b - r + k)).append(' ').append(pt(rt - r + k, b)).append(' ').append(pt(rt - r, b)).append(" c ")
                .append(pt(l + r, b)).append(" l ")
                .append(pt(l + r - k, b)).append(' ').append(pt(l, b - r + k)).append(' ').append(pt(l, b - r)).append(" c ")
                .append(pt(l, t + r)).append(" l ")
                .append(pt(l, t + r - k)).append(' ').append(pt(l + r - k, t)).append(' ').append(pt(l + r, t)).append(" c h ");
        sb.append(fill != null && stroke != null ? "B" : fill != null ? "f" : "S").append('\n');
        raw(sb.toString());
    }

    void image(PDImageXObject image, float x, float top, float w, float h) throws IOException {
        COSName name = page.pdPage.getResources().add(image);
        raw("q " + num(w * scale) + " 0 0 " + num(h * scale) + ' ' + num(x * scale) + ' '
                + num(pageHeightPt - (top + h) * scale) + " cm /" + name.getName() + " Do Q\n");
    }

    /** A QR code filling the {@code size} x {@code size} square at (x, top), without quiet zone. */
    void qr(String payload, float x, float top, float size, int rgb) {
        qr(payload, x, top, size, rgb, ErrorCorrectionLevel.M);
    }

    /** Level H when something is drawn over the middle of the code (the KHQR currency badge). */
    void qr(String payload, float x, float top, float size, int rgb, ErrorCorrectionLevel level) {
        BitMatrix m;
        try {
            m = new QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, 0, 0,
                    Map.of(EncodeHintType.MARGIN, 0, EncodeHintType.ERROR_CORRECTION, level,
                            EncodeHintType.CHARACTER_SET, "UTF-8"));
        } catch (WriterException e) {
            throw new IllegalArgumentException("Cannot encode QR code", e);
        }
        float module = size / m.getWidth();
        StringBuilder sb = new StringBuilder(color(rgb, false));
        for (int row = 0; row < m.getHeight(); row++) {
            int col = 0;
            while (col < m.getWidth()) {
                if (!m.get(col, row)) {
                    col++;
                    continue;
                }
                int start = col;
                while (col < m.getWidth() && m.get(col, row)) col++;
                // Slightly overlapping modules avoid hairline gaps in viewers
                float rx = x + start * module, ry = top + row * module;
                sb.append(num(rx * scale)).append(' ').append(num(pageHeightPt - (ry + module + 0.2f) * scale)).append(' ')
                        .append(num((col - start) * module * scale)).append(' ').append(num((module + 0.2f) * scale)).append(" re\n");
            }
        }
        sb.append("f\n");
        raw(sb.toString());
    }

    private void raw(String ops) {
        page.ops.add(ops);
    }

    private String pt(float x, float y) {
        return num(x * scale) + ' ' + num(pageHeightPt - y * scale);
    }

    private static String color(int rgb, boolean stroke) {
        return num(((rgb >> 16) & 0xFF) / 255f) + ' ' + num(((rgb >> 8) & 0xFF) / 255f) + ' '
                + num((rgb & 0xFF) / 255f) + (stroke ? " RG " : " rg ");
    }

    private static String num(float v) {
        return String.format(Locale.ROOT, "%.3f", v);
    }

    // ----------------------------------------------------------------- finish

    private static final List<String> SUBSET_TABLES = List.of(
            "head", "hhea", "loca", "maxp", "cvt ", "prep", "glyf", "hmtx", "fpgm", "gasp",
            "cmap", "name", "OS/2", "post");

    /** Subsets the fonts and writes every page's content. Call once, before saving. */
    void finish() throws IOException {
        Map<Face, PDType0Font> pdFonts = new EnumMap<>(Face.class);
        Map<Face, Map<Integer, Integer>> newIds = new EnumMap<>(Face.class);
        for (Map.Entry<Face, Set<Integer>> e : usedGlyphs.entrySet()) {
            Face face = e.getKey();
            TrueTypeFont ttf = new TTFParser().parse(new RandomAccessReadBuffer(fonts.bytes(face)));
            try {
                // Only the tables a PDF reader needs: the text is already shaped, so the large
                // OpenType layout tables (GSUB/GPOS) would only add weight
                TTFSubsetter subsetter = new TTFSubsetter(ttf, SUBSET_TABLES);
                subsetter.addGlyphIds(e.getValue());
                usedChars.getOrDefault(face, Set.of()).forEach(subsetter::add);
                ByteArrayOutputStream subset = new ByteArrayOutputStream();
                subsetter.writeToStream(subset);
                Map<Integer, Integer> oldByNew = subsetter.getGIDMap();
                Map<Integer, Integer> newByOld = new HashMap<>();
                oldByNew.forEach((newId, oldId) -> newByOld.put(oldId, newId));
                newIds.put(face, newByOld);
                // The subset is embedded as is: glyph ID = code with Identity encoding
                pdFonts.put(face, PDType0Font.load(document, new ByteArrayInputStream(subset.toByteArray()), false));
            } finally {
                ttf.close();
            }
        }

        for (Page p : pages) {
            PDResources resources = p.pdPage.getResources();
            Map<Face, String> fontNames = new EnumMap<>(Face.class);
            PDStream stream = new PDStream(document);
            try (OutputStream out = stream.createOutputStream(COSName.FLATE_DECODE)) {
                for (Object op : p.ops) {
                    if (op instanceof String s) {
                        out.write(s.getBytes(StandardCharsets.US_ASCII));
                        continue;
                    }
                    GlyphRun run = (GlyphRun) op;
                    String fontName = fontNames.computeIfAbsent(run.face(),
                            f -> resources.add(pdFonts.get(f)).getName());
                    Map<Integer, Integer> ids = newIds.get(run.face());
                    StringBuilder sb = new StringBuilder("/Span <</ActualText <FEFF");
                    for (char ch : run.text().toCharArray()) {
                        sb.append(String.format("%04X", (int) ch));
                    }
                    sb.append(">>> BDC\n").append(color(run.rgb(), false))
                            .append("BT /").append(fontName).append(' ').append(num(run.sizePt())).append(" Tf\n");
                    for (int i = 0; i < run.glyphs().length; i++) {
                        sb.append("1 0 0 1 ").append(num(run.x()[i])).append(' ').append(num(run.y()[i])).append(" Tm ")
                                .append(String.format("<%04X>", ids.get(run.glyphs()[i]))).append(" Tj\n");
                    }
                    sb.append("ET EMC\n");
                    out.write(sb.toString().getBytes(StandardCharsets.US_ASCII));
                }
            }
            p.pdPage.setContents(stream);
        }
    }
}
