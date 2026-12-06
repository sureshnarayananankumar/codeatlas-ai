package com.codeatlas.engine.rag;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Reciprocal Rank Fusion (Cormack et al., 2009): score(d) = sum_i 1 / (k + rank_i(d)). */
public final class RankFusion {

    public static final int DEFAULT_K = 60;

    private RankFusion() {
    }

    @SafeVarargs
    public static List<ScoredChunk> rrf(int k, int limit, List<ScoredChunk>... lists) {
        Map<String, Double> scores = new LinkedHashMap<>();
        Map<String, Chunk> byId = new LinkedHashMap<>();
        for (List<ScoredChunk> list : lists) {
            for (ScoredChunk sc : list) {
                scores.merge(sc.chunk().id(), 1.0 / (k + sc.rank()), Double::sum);
                byId.putIfAbsent(sc.chunk().id(), sc.chunk());
            }
        }
        List<Map.Entry<String, Double>> entries = new ArrayList<>(scores.entrySet());
        entries.sort((a, b) -> a.getValue().equals(b.getValue()) ? a.getKey().compareTo(b.getKey()) : Double.compare(b.getValue(), a.getValue()));
        List<ScoredChunk> out = new ArrayList<>();
        for (int i = 0; i < Math.min(limit, entries.size()); i++) {
            out.add(new ScoredChunk(byId.get(entries.get(i).getKey()), entries.get(i).getValue(), i + 1));
        }
        return out;
    }
}
