package com.codeatlas.engine.rag;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Lower-cases, splits on non-alphanumerics, splits camelCase / snake_case identifiers, removes stop words, light stemming. */
public final class Tokenizer {

    private static final Set<String> STOP = Set.of(
            "a", "an", "and", "are", "as", "at", "be", "by", "for", "from", "has", "have", "how", "i", "in", "is",
            "it", "its", "of", "on", "or", "that", "the", "this", "to", "was", "what", "when", "where", "which",
            "who", "why", "will", "with", "do", "does", "can", "should", "we", "you", "our", "my", "me", "if",
            "into", "than", "then", "there", "these", "those", "they", "them", "so", "not", "no", "but", "about");

    private Tokenizer() {
    }

    public static List<String> tokenize(String text) {
        List<String> out = new ArrayList<>();
        if (text == null || text.isEmpty()) return out;
        // split identifiers: camelCase -> camel Case ; snake_case -> snake case
        String spaced = text.replaceAll("([a-z0-9])([A-Z])", "$1 $2").replace('_', ' ');
        for (String raw : spaced.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+")) {
            if (raw.isEmpty() || raw.length() > 40 || STOP.contains(raw)) continue;
            out.add(stem(raw));
        }
        return out;
    }

    /** Very small suffix stripper; keeps behaviour predictable and language-agnostic enough for docs and code. */
    static String stem(String w) {
        if (w.length() > 5 && w.endsWith("ies")) return w.substring(0, w.length() - 3) + "y";
        if (w.length() > 5 && w.endsWith("ing")) return w.substring(0, w.length() - 3);
        if (w.length() > 4 && w.endsWith("ed")) return w.substring(0, w.length() - 2);
        if (w.length() > 3 && w.endsWith("es") && (w.endsWith("ses") || w.endsWith("xes") || w.endsWith("ches")))
            return w.substring(0, w.length() - 2);
        if (w.length() > 3 && w.endsWith("s") && !w.endsWith("ss")) return w.substring(0, w.length() - 1);
        return w;
    }

    /** Rough token estimate used for budgets and cost: ~4 characters per token for English/code. */
    public static int estimateTokens(String text) {
        if (text == null || text.isEmpty()) return 0;
        return Math.max(1, (int) Math.ceil(text.length() / 4.0));
    }
}
