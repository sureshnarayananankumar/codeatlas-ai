package com.codeatlas.engine.rag;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * In-memory retriever composing BM25 + vector search with Reciprocal Rank Fusion and optional reranking.
 * Records per-stage latency so the UI and the benchmark can show where time goes.
 */
public final class HybridRetriever {

    private final Bm25Index bm25 = new Bm25Index();
    private final VectorIndex vectors = new VectorIndex();
    private final Function<String, float[]> queryEmbedder;
    private final Reranker reranker;
    private final int candidatePool;

    public HybridRetriever(Function<String, float[]> queryEmbedder, Reranker reranker, int candidatePool) {
        this.queryEmbedder = queryEmbedder;
        this.reranker = reranker;
        this.candidatePool = candidatePool;
    }

    public void add(Chunk chunk, float[] vector) {
        bm25.add(chunk);
        vectors.add(chunk, vector);
    }

    public int size() {
        return bm25.size();
    }

    public record Result(List<ScoredChunk> hits, Map<String, Double> stageMillis) {
    }

    public Result search(String query, RetrievalStrategy strategy, int k) {
        Map<String, Double> t = new LinkedHashMap<>();
        long s0 = System.nanoTime();
        List<ScoredChunk> out;
        switch (strategy) {
            case BM25 -> {
                out = bm25.search(query, k);
                t.put("bm25", ms(s0));
            }
            case VECTOR -> {
                float[] q = queryEmbedder.apply(query);
                t.put("embed", ms(s0));
                long s1 = System.nanoTime();
                out = vectors.search(q, k);
                t.put("vector", ms(s1));
            }
            case HYBRID, HYBRID_RERANK -> {
                List<ScoredChunk> lex = bm25.search(query, candidatePool);
                t.put("bm25", ms(s0));
                long s1 = System.nanoTime();
                float[] q = queryEmbedder.apply(query);
                List<ScoredChunk> sem = vectors.search(q, candidatePool);
                t.put("vector", ms(s1));
                long s2 = System.nanoTime();
                int fusedLimit = strategy == RetrievalStrategy.HYBRID ? k : candidatePool;
                out = RankFusion.rrf(RankFusion.DEFAULT_K, fusedLimit, lex, sem);
                t.put("fusion", ms(s2));
                if (strategy == RetrievalStrategy.HYBRID_RERANK && reranker != null) {
                    long s3 = System.nanoTime();
                    out = reranker.rerank(query, out, k);
                    t.put("rerank", ms(s3));
                }
            }
            default -> throw new IllegalArgumentException("Unknown strategy " + strategy);
        }
        t.put("total", ms(s0));
        return new Result(out.size() > k ? out.subList(0, k) : out, t);
    }

    private static double ms(long start) {
        return (System.nanoTime() - start) / 1_000_000.0;
    }
}
