package com.spring.app.service.pdf;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.awt.Font;
import java.awt.FontFormatException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.EnumMap;
import java.util.Map;

/**
 * Noto Sans Khmer (SIL Open Font License, see fonts/NotoSansKhmer-OFL.txt), loaded once.
 * The same file serves Java's shaping (awt) and the PDF embedding, so glyph IDs agree.
 */
@Component
class KhmerFonts {

    private final Map<PdfTextWriter.Style, byte[]> bytes = new EnumMap<>(PdfTextWriter.Style.class);
    private final Map<PdfTextWriter.Style, Font> awt = new EnumMap<>(PdfTextWriter.Style.class);

    KhmerFonts() {
        load(PdfTextWriter.Style.REGULAR, "fonts/NotoSansKhmer-Regular.ttf");
        load(PdfTextWriter.Style.BOLD, "fonts/NotoSansKhmer-Bold.ttf");
    }

    private void load(PdfTextWriter.Style style, String path) {
        try (InputStream in = new ClassPathResource(path).getInputStream()) {
            byte[] data = in.readAllBytes();
            bytes.put(style, data);
            awt.put(style, Font.createFont(Font.TRUETYPE_FONT, new ByteArrayInputStream(data)));
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot load " + path, e);
        } catch (FontFormatException e) {
            throw new IllegalStateException("Invalid font " + path, e);
        }
    }

    byte[] bytes(PdfTextWriter.Style style) {
        return bytes.get(style);
    }

    Font awt(PdfTextWriter.Style style) {
        return awt.get(style);
    }
}
