package me.nilushan.timetables_be.export;

import com.lowagie.text.Chunk;
import com.lowagie.text.Font;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.BaseFont;
import com.lowagie.text.pdf.LayoutProcessor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.awt.Color;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

@Component
@Slf4j
public class NotoPdfFontManager {

    private BaseFont latinRegular;
    private BaseFont latinBold;
    private BaseFont sinhalaRegular;
    private BaseFont sinhalaBold;
    private BaseFont tamilRegular;
    private BaseFont tamilBold;
    private volatile boolean initialized = false;

    private enum ScriptType {
        LATIN,
        SINHALA,
        TAMIL
    }

    public synchronized void ensureInitialized() {
        if (initialized) return;
        try {
            if (!LayoutProcessor.isEnabled()) {
                LayoutProcessor.enableKernLiga();
            }
            latinRegular = loadEmbeddedFont("fonts/NotoSans-Regular.ttf");
            latinBold = loadEmbeddedFont("fonts/NotoSans-Bold.ttf");
            sinhalaRegular = loadEmbeddedFont("fonts/NotoSansSinhala-Regular.ttf");
            sinhalaBold = loadEmbeddedFont("fonts/NotoSansSinhala-Bold.ttf");
            tamilRegular = loadEmbeddedFont("fonts/NotoSansTamil-Regular.ttf");
            tamilBold = loadEmbeddedFont("fonts/NotoSansTamil-Bold.ttf");
            initialized = true;
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to initialize embedded Noto PDF fonts", ex);
        }
    }

    private BaseFont loadEmbeddedFont(String classpathPath) throws Exception {
        ClassPathResource resource = new ClassPathResource(classpathPath);
        byte[] bytes;
        try (InputStream is = resource.getInputStream()) {
            bytes = is.readAllBytes();
        }
        // Write to a temporary TTF file so OpenPDF LayoutProcessor & AWT Font shaper resolve both BaseFont and GSUB tables
        Path tempFont = Files.createTempFile("noto-", ".ttf");
        tempFont.toFile().deleteOnExit();
        Files.write(tempFont, bytes);
        String absPath = tempFont.toAbsolutePath().toString();

        BaseFont baseFont = BaseFont.createFont(absPath, BaseFont.IDENTITY_H, BaseFont.EMBEDDED, true, bytes, null);
        try {
            LayoutProcessor.loadFont(baseFont, absPath);
        } catch (Exception e) {
            log.warn("LayoutProcessor font registration warning for {}: {}", classpathPath, e.getMessage());
        }
        return baseFont;
    }

    /**
     * Splits mixed Latin / Sinhala / Tamil text into script-coherent runs and builds an OpenPDF Phrase
     * with the matching embedded Noto font so conjuncts and vowel modifiers shape properly.
     */
    public Phrase buildPhrase(String text, float size, boolean bold, Color color) {
        ensureInitialized();
        Phrase phrase = new Phrase();
        if (text == null || text.isEmpty()) {
            return phrase;
        }

        StringBuilder currentRun = new StringBuilder();
        ScriptType currentScript = null;

        int i = 0;
        while (i < text.length()) {
            int cp = text.codePointAt(i);
            int charCount = Character.charCount(cp);

            ScriptType charScript;
            if (cp == 0x200D || cp == 0x200C) {
                // Keep ZWJ / ZWNJ in the active script run so Indic conjuncts like ශ්‍රී never break
                charScript = currentScript != null ? currentScript : ScriptType.LATIN;
            } else if (cp >= 0x0D80 && cp <= 0x0DFF) {
                charScript = ScriptType.SINHALA;
            } else if (cp >= 0x0B80 && cp <= 0x0BFF) {
                charScript = ScriptType.TAMIL;
            } else if (Character.isWhitespace(cp) && currentScript != null && currentScript != ScriptType.LATIN) {
                charScript = currentScript;
            } else {
                charScript = ScriptType.LATIN;
            }

            if (currentScript != null && charScript != currentScript && !currentRun.isEmpty()) {
                phrase.add(createChunk(currentRun.toString(), currentScript, size, bold, color));
                currentRun.setLength(0);
            }

            currentScript = charScript;
            currentRun.appendCodePoint(cp);
            i += charCount;
        }

        if (!currentRun.isEmpty() && currentScript != null) {
            phrase.add(createChunk(currentRun.toString(), currentScript, size, bold, color));
        }

        return phrase;
    }

    private Chunk createChunk(String text, ScriptType script, float size, boolean bold, Color color) {
        BaseFont bf = switch (script) {
            case SINHALA -> bold ? sinhalaBold : sinhalaRegular;
            case TAMIL -> bold ? tamilBold : tamilRegular;
            case LATIN -> bold ? latinBold : latinRegular;
        };
        int style = Font.NORMAL;
        Font font = new Font(bf, size, style, color);
        return new Chunk(text, font);
    }

    public Font defaultFont(float size, boolean bold, Color color) {
        ensureInitialized();
        return new Font(bold ? latinBold : latinRegular, size, Font.NORMAL, color);
    }
}
