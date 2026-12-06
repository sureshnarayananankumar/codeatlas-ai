package com.codeatlas.documents;

import com.codeatlas.common.ApiException;
import com.codeatlas.engine.code.SourceAnalyzer;
import org.springframework.ai.document.Document;
import org.springframework.ai.reader.pdf.PagePdfDocumentReader;
import org.springframework.ai.reader.tika.TikaDocumentReader;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/** Turns uploaded bytes into plain text. PDF via Spring AI's PDFBox reader, DOCX via Spring AI's Tika reader. */
@Component
public class DocumentParser {

    public record Parsed(String text, String contentType, boolean sourceCode) {
    }

    public Parsed parse(String filename, byte[] bytes) {
        String name = filename.toLowerCase(Locale.ROOT);
        if (name.endsWith(".pdf")) {
            requireMagic(bytes, "%PDF", "PDF");
            List<Document> pages = new PagePdfDocumentReader(named(bytes, filename)).get();
            return new Parsed(join(pages), "pdf", false);
        }
        if (name.endsWith(".docx")) {
            requireMagic(bytes, "PK", "DOCX");
            return new Parsed(join(new TikaDocumentReader(named(bytes, filename)).get()), "docx", false);
        }
        if (name.endsWith(".md") || name.endsWith(".markdown")) return new Parsed(utf8(bytes), "markdown", false);
        if (name.endsWith(".txt")) return new Parsed(utf8(bytes), "text", false);
        if (SourceAnalyzer.isSource(name) || name.endsWith(".sql") || name.endsWith(".yml") || name.endsWith(".yaml")) {
            return new Parsed(utf8(bytes), "code:" + SourceAnalyzer.language(name).toLowerCase(Locale.ROOT), true);
        }
        throw ApiException.badRequest("Unsupported file type. Use PDF, DOCX, TXT, Markdown or source code.");
    }

    private static String join(List<Document> docs) {
        return docs.stream().<String>map(d -> d.getText() == null ? "" : d.getText()).collect(Collectors.joining("\n\n"));
    }

    private static String utf8(byte[] b) {
        String s = new String(b, StandardCharsets.UTF_8);
        if (s.indexOf('\u0000') >= 0) throw ApiException.badRequest("File looks binary, not text");
        return s;
    }

    private static void requireMagic(byte[] b, String magic, String type) {
        byte[] m = magic.getBytes(StandardCharsets.US_ASCII);
        if (b.length < m.length) throw ApiException.badRequest("Not a valid " + type + " file");
        for (int i = 0; i < m.length; i++) if (b[i] != m[i]) throw ApiException.badRequest("Not a valid " + type + " file");
    }

    private static ByteArrayResource named(byte[] bytes, String filename) {
        return new ByteArrayResource(bytes) {
            @Override
            public String getFilename() {
                return filename;
            }
        };
    }
}
