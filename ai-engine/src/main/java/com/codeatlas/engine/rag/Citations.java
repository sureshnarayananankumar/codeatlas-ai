package com.codeatlas.engine.rag;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Builds numbered context blocks for prompting and validates the [n] citations an answer uses. */
public final class Citations {

    private static final Pattern MARK = Pattern.compile("\\[(\\d{1,3})]");

    private Citations() {
    }

    public record Source(int number, String chunkId, String docId, String title, String section, String snippet) {
    }

    public static List<Source> sources(List<ScoredChunk> chunks) {
        List<Source> out = new ArrayList<>();
        int n = 1;
        for (ScoredChunk sc : chunks) {
            Chunk c = sc.chunk();
            String snip = c.text().length() > 280 ? c.text().substring(0, 277) + "..." : c.text();
            out.add(new Source(n++, c.id(), c.docId(), c.title(), c.metadata().getOrDefault("section", ""), snip));
        }
        return out;
    }

    /** Context block where each source is fenced so retrieved text cannot masquerade as instructions. */
    public static String contextBlock(List<ScoredChunk> chunks) {
        StringBuilder sb = new StringBuilder();
        int n = 1;
        for (ScoredChunk sc : chunks) {
            sb.append("<source id=\"").append(n++).append("\" title=\"").append(sc.chunk().title().replace("\"", "'")).append("\">\n");
            sb.append(sc.chunk().text().replace("</source>", "</ source>")).append("\n</source>\n");
        }
        return sb.toString();
    }

    /** Distinct citation numbers used in an answer, in order of first appearance. */
    public static List<Integer> cited(String answer) {
        Set<Integer> s = new LinkedHashSet<>();
        Matcher m = MARK.matcher(answer == null ? "" : answer);
        while (m.find()) s.add(Integer.parseInt(m.group(1)));
        return new ArrayList<>(s);
    }

    /** Removes citation markers that point at sources that do not exist (hallucinated citations). */
    public static String stripInvalid(String answer, int sourceCount) {
        Matcher m = MARK.matcher(answer);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            int n = Integer.parseInt(m.group(1));
            m.appendReplacement(sb, n >= 1 && n <= sourceCount ? Matcher.quoteReplacement(m.group()) : "");
        }
        m.appendTail(sb);
        return sb.toString();
    }
}
