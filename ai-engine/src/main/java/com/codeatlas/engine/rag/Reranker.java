package com.codeatlas.engine.rag;

import java.util.ArrayList;
import java.util.List;

/** Re-orders a candidate list using a (usually more expensive) relevance model. */
public interface Reranker {

    /** Returns a relevance score for (query, chunk); higher is more relevant. */
    double score(String query, Chunk chunk);

    String name();

    default List<ScoredChunk> rerank(String query, List<ScoredChunk> candidates, int limit) {
        record S(Chunk c, double s, int originalRank) {
        }
        List<S> scored = new ArrayList<>();
        for (ScoredChunk sc : candidates) scored.add(new S(sc.chunk(), score(query, sc.chunk()), sc.rank()));
        scored.sort((a, b) -> a.s() == b.s() ? Integer.compare(a.originalRank(), b.originalRank()) : Double.compare(b.s(), a.s()));
        List<ScoredChunk> out = new ArrayList<>();
        for (int i = 0; i < Math.min(limit, scored.size()); i++) out.add(new ScoredChunk(scored.get(i).c(), scored.get(i).s(), i + 1));
        return out;
    }
}
