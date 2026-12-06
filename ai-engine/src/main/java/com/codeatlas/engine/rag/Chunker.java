package com.codeatlas.engine.rag;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Structure-aware chunker.
 * <ul>
 *   <li>Prose / Markdown: splits on headings and paragraphs, then packs sentences into windows of
 *       {@code maxTokens} with {@code overlapTokens} of overlap. Heading text is carried as section metadata.</li>
 *   <li>Source code: splits on blank-line separated top-level blocks (classes, functions) and packs them.</li>
 * </ul>
 */
public final class Chunker {

    private static final Pattern SENTENCE = Pattern.compile("(?<=[.!?])\\s+(?=[A-Z0-9\"'(\\[])");
    private static final Pattern HEADING = Pattern.compile("^#{1,6}\\s+(.*)$");

    private final int maxTokens;
    private final int overlapTokens;

    public Chunker(int maxTokens, int overlapTokens) {
        if (maxTokens < 16) throw new IllegalArgumentException("maxTokens must be >= 16");
        if (overlapTokens < 0 || overlapTokens >= maxTokens) throw new IllegalArgumentException("invalid overlap");
        this.maxTokens = maxTokens;
        this.overlapTokens = overlapTokens;
    }

    public static Chunker defaults() {
        return new Chunker(256, 40);
    }

    public List<Chunk> chunk(String docId, String title, String text, boolean sourceCode) {
        return sourceCode ? chunkCode(docId, title, text) : chunkProse(docId, title, text);
    }

    private List<Chunk> chunkProse(String docId, String title, String text) {
        List<Chunk> out = new ArrayList<>();
        String section = "";
        List<String> sentences = new ArrayList<>();
        List<String> sectionsOfSentence = new ArrayList<>();
        for (String para : text.replace("\r", "").split("\n\\s*\n")) {
            String p = para.strip();
            if (p.isEmpty()) continue;
            String firstLine = p.lines().findFirst().orElse("");
            var hm = HEADING.matcher(firstLine);
            if (hm.matches()) {
                section = hm.group(1).strip();
                p = p.substring(firstLine.length()).strip();
                if (p.isEmpty()) continue;
            }
            for (String s : SENTENCE.split(p.replaceAll("\\s*\n\\s*", " "))) {
                if (!s.isBlank()) {
                    sentences.add(s.strip());
                    sectionsOfSentence.add(section);
                }
            }
        }
        int i = 0;
        int pos = 0;
        while (i < sentences.size()) {
            StringBuilder sb = new StringBuilder();
            int tokens = 0;
            int j = i;
            String sec = sectionsOfSentence.get(i);
            while (j < sentences.size()) {
                int t = Tokenizer.estimateTokens(sentences.get(j));
                if (tokens > 0 && tokens + t > maxTokens) break;
                if (sb.length() > 0) sb.append(' ');
                sb.append(sentences.get(j));
                tokens += t;
                j++;
            }
            out.add(make(docId, title, sb.toString(), pos++, sec, "prose"));
            if (j >= sentences.size()) break;
            // step back to create overlap
            int back = j;
            int ov = 0;
            while (back - 1 > i && ov + Tokenizer.estimateTokens(sentences.get(back - 1)) <= overlapTokens) {
                back--;
                ov += Tokenizer.estimateTokens(sentences.get(back));
            }
            i = back;
        }
        return out;
    }

    private List<Chunk> chunkCode(String docId, String title, String text) {
        List<Chunk> out = new ArrayList<>();
        String[] blocks = text.replace("\r", "").split("\n\\s*\n");
        StringBuilder sb = new StringBuilder();
        int tokens = 0;
        int pos = 0;
        int line = 1;
        int startLine = 1;
        for (String b : blocks) {
            int t = Tokenizer.estimateTokens(b);
            if (tokens > 0 && tokens + t > maxTokens) {
                Chunk c = make(docId, title, sb.toString(), pos++, "lines " + startLine + "-" + (line - 1), "code");
                out.add(c);
                sb.setLength(0);
                tokens = 0;
                startLine = line;
            }
            if (t > maxTokens) {
                // hard split very large blocks by lines
                for (String part : splitLines(b, maxTokens)) {
                    out.add(make(docId, title, part, pos++, "lines ~" + line, "code"));
                }
            } else {
                if (sb.length() > 0) sb.append("\n\n");
                sb.append(b);
                tokens += t;
            }
            line += (int) b.lines().count() + 1;
        }
        if (sb.length() > 0) out.add(make(docId, title, sb.toString(), pos, "lines " + startLine + "-" + line, "code"));
        return out;
    }

    private List<String> splitLines(String block, int max) {
        List<String> parts = new ArrayList<>();
        StringBuilder sb = new StringBuilder();
        for (String l : block.split("\n")) {
            if (Tokenizer.estimateTokens(sb + l) > max && sb.length() > 0) {
                parts.add(sb.toString());
                sb.setLength(0);
            }
            sb.append(l).append('\n');
        }
        if (sb.length() > 0) parts.add(sb.toString());
        return parts;
    }

    private Chunk make(String docId, String title, String text, int pos, String section, String kind) {
        Map<String, String> md = new HashMap<>();
        md.put("section", section == null ? "" : section);
        md.put("kind", kind);
        return new Chunk(docId + "#" + pos, docId, title, text, pos, md);
    }
}
