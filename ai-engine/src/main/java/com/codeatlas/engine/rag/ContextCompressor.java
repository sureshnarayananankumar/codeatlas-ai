package com.codeatlas.engine.rag;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Extractive context compression: keeps the sentences of each retrieved chunk that share terms with the
 * query (plus the first sentence for coherence) until a token budget is reached.
 */
public final class ContextCompressor {

    private ContextCompressor() {
    }

    public record Compressed(List<ScoredChunk> chunks, int tokensBefore, int tokensAfter) {
    }

    public static Compressed compress(String query, List<ScoredChunk> chunks, int tokenBudget) {
        Set<String> q = new HashSet<>(Tokenizer.tokenize(query));
        int before = 0;
        int after = 0;
        List<ScoredChunk> out = new ArrayList<>();
        for (ScoredChunk sc : chunks) {
            String text = sc.chunk().text();
            before += Tokenizer.estimateTokens(text);
            if (after >= tokenBudget) break;
            boolean isCode = "code".equals(sc.chunk().metadata().get("kind"));
            String kept;
            if (isCode) {
                kept = text;
            } else {
                String[] sentences = text.split("(?<=[.!?])\\s+");
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < sentences.length; i++) {
                    boolean overlap = false;
                    for (String t : Tokenizer.tokenize(sentences[i])) {
                        if (q.contains(t)) {
                            overlap = true;
                            break;
                        }
                    }
                    if (i == 0 || overlap) {
                        if (sb.length() > 0) sb.append(' ');
                        sb.append(sentences[i]);
                    }
                }
                kept = sb.toString();
            }
            int t = Tokenizer.estimateTokens(kept);
            if (after + t > tokenBudget) {
                int allowedChars = Math.max(0, (tokenBudget - after) * 4);
                kept = kept.substring(0, Math.min(kept.length(), allowedChars));
                t = Tokenizer.estimateTokens(kept);
            }
            after += t;
            Chunk c = sc.chunk();
            out.add(new ScoredChunk(new Chunk(c.id(), c.docId(), c.title(), kept, c.position(), c.metadata()), sc.score(), sc.rank()));
        }
        return new Compressed(out, before, after);
    }
}
