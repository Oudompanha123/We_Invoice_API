package com.spring.app.service.pdf;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.awt.Font;
import java.awt.FontFormatException;
import java.awt.font.FontRenderContext;
import java.awt.font.LineMetrics;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.EnumMap;
import java.util.Map;

/**
 * The tax invoice fonts (SIL Open Font License, see fonts/OFL-*.txt), loaded once.
 * The same file serves Java's shaping (awt) and the PDF subset, so glyph IDs agree.
 */
@Component
public class FontLibrary {

    /** The faces the Figma tax invoice template uses. */
    public enum Face {
        INTER_REGULAR("fonts/Inter-Regular.ttf"),
        INTER_MEDIUM("fonts/Inter-Medium.ttf"),
        INTER_SEMIBOLD("fonts/Inter-SemiBold.ttf"),
        INTER_BOLD("fonts/Inter-Bold.ttf"),
        KHMER_SC_MEDIUM("fonts/NotoSerifKhmer-SemiCondensedMedium.ttf"),
        KHMER_SC_SEMIBOLD("fonts/NotoSerifKhmer-SemiCondensedSemiBold.ttf"),
        KHMER_SC_BOLD("fonts/NotoSerifKhmer-SemiCondensedBold.ttf"),
        KHMER_MEDIUM("fonts/NotoSerifKhmer-Medium.ttf"),
        KHMER_SEMIBOLD("fonts/NotoSerifKhmer-SemiBold.ttf");

        final String path;

        Face(String path) {
            this.path = path;
        }
    }

    /** Ascent and descent per 1 unit of font size, from the font's hhea metrics. */
    public record Metrics(float ascent, float descent) {
        public float lineHeight() {
            return ascent + descent;
        }
    }

    private static final FontRenderContext FRC = new FontRenderContext(null, false, true);

    private final Map<Face, byte[]> bytes = new EnumMap<>(Face.class);
    private final Map<Face, Font> awt = new EnumMap<>(Face.class);
    private final Map<Face, Metrics> metrics = new EnumMap<>(Face.class);

    public FontLibrary() {
        for (Face face : Face.values()) {
            try (InputStream in = new ClassPathResource(face.path).getInputStream()) {
                byte[] data = in.readAllBytes();
                Font font = Font.createFont(Font.TRUETYPE_FONT, new ByteArrayInputStream(data)).deriveFont(1000f);
                LineMetrics lm = font.getLineMetrics("Hg", FRC);
                bytes.put(face, data);
                awt.put(face, font);
                metrics.put(face, new Metrics(lm.getAscent() / 1000f, lm.getDescent() / 1000f));
            } catch (IOException e) {
                throw new UncheckedIOException("Cannot load " + face.path, e);
            } catch (FontFormatException e) {
                throw new IllegalStateException("Invalid font " + face.path, e);
            }
        }
    }

    byte[] bytes(Face face) {
        return bytes.get(face);
    }

    /** The font at size 1000, so glyph positions come out in thousandths of an em. */
    Font awt(Face face) {
        return awt.get(face);
    }

    Metrics metrics(Face face) {
        return metrics.get(face);
    }

    static FontRenderContext frc() {
        return FRC;
    }
}
