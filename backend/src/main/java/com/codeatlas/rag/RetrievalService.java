package com.codeatlas.rag;

import com.codeatlas.common.ApiException;
import com.codeatlas.common.Maps;
import com.codeatlas.engine.rag.RankFusion;
import com.codeatlas.engine.rag.RetrievalStrategy;
import com.codeatlas.engine.rag.ScoredChunk;
import com.codeatlas.gateway.Caller;
import com.codeatlas.gateway.ModelGateway;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Executes the four retrieval strategies over a tenant's corpus and reports per-stage latency and any degradation
 * (e.g. vector search unavailable -> lexical only), so the UI never presents a degraded result as the requested one.
 */
@Service
public class RetrievalService {

    private static final Logger log = LoggerFactory.getLogger(RetrievalService.class);
    public static final int POOL = 20;

    private final ChunkStore store;
    private final ModelGateway gateway;
    private final LlmReranker reranker;
    private final OpenSearchKeywordIndex openSearch;

    public RetrievalService(ChunkStore store, ModelGateway gateway, LlmReranker reranker, OpenSearchKeywordIndex openSearch) {
        this.store = store;
        this.gateway = gateway;
        this.reranker = reranker;
        this.openSearch = openSearch;
    }

    public record Result(RetrievalStrategy requested, RetrievalStrategy executed, List<ScoredChunk> hits, Map<String, Double> stageMillis,
                         List<String> notes, String embedder, long rerankTokens) {
    }

    public Result search(Caller caller, String query, RetrievalStrategy strategy, int k, String kind, String collection) {
        if (query == null || query.isBlank()) throw ApiException.badRequest("Query is empty");
        if (query.length() > 2000) throw ApiException.badRequest("Query is too long");
        Map<String, Double> t = new LinkedHashMap<>();
        List<String> notes = new ArrayList<>();
        long start = System.nanoTime();
        RetrievalStrategy executed = strategy;
        String embedder = store.activeEmbedder(caller.tenantId(), kind);
        List<ScoredChunk> lexical = List.of();
        List<ScoredChunk> semantic = List.of();
        boolean needLex = strategy != RetrievalStrategy.VECTOR;
        boolean needVec = strategy != RetrievalStrategy.BM25;
        int pool = strategy == RetrievalStrategy.BM25 || strategy == RetrievalStrategy.VECTOR ? k : POOL;
        if (needLex) {
            long s = System.nanoTime();
            lexical = openSearch.enabled() ? openSearch.search(caller.tenantId(), kind, query, pool) : store.bm25Search(caller.tenantId(), kind, query, pool, collection);
            t.put("bm25", ms(s));
        }
        if (needVec) {
            if (embedder == null) {
                notes.add("No embedded documents yet");
            } else {
                try {
                    long s = System.nanoTime();
                    float[] q = gateway.embedQueryWith(caller.withFeature("query-embed"), embedder, query);
                    t.put("embed", ms(s));
                    long s2 = System.nanoTime();
                    semantic = store.vectorSearch(caller.tenantId(), kind, embedder, q, pool, collection);
                    t.put("vector", ms(s2));
                } catch (ApiException e) {
                    notes.add("Vector search unavailable: " + e.getMessage());
                    log.warn("vector search degraded: {}", e.getMessage());
                }
            }
            if (embedder != null && embedder.startsWith("local:")) notes.add("Embeddings use the offline lexical hashing embedder, not a semantic model");
        }
        List<ScoredChunk> hits;
        long rerankTokens = 0;
        switch (strategy) {
            case BM25 -> hits = lexical;
            case VECTOR -> {
                hits = semantic;
                if (semantic.isEmpty() && !lexical.isEmpty()) executed = RetrievalStrategy.BM25;
            }
            default -> {
                long s = System.nanoTime();
                if (semantic.isEmpty()) {
                    hits = lexical;
                    executed = RetrievalStrategy.BM25;
                    notes.add("Hybrid degraded to BM25 only");
                } else {
                    hits = RankFusion.rrf(RankFusion.DEFAULT_K, strategy == RetrievalStrategy.HYBRID ? k : POOL, lexical, semantic);
                }
                t.put("fusion", ms(s));
                if (strategy == RetrievalStrategy.HYBRID_RERANK && !hits.isEmpty()) {
                    if (gateway.hasChatProvider(caller.tenantId())) {
                        try {
                            long s2 = System.nanoTime();
                            LlmReranker.Reranked rr = reranker.rerank(caller, query, hits.subList(0, Math.min(POOL, hits.size())), k);
                            hits = rr.hits();
                            rerankTokens = rr.tokens();
                            t.put("rerank", ms(s2));
                            notes.add("Reranked by " + rr.model());
                        } catch (RuntimeException e) {
                            notes.add("Reranker failed; showing fused order");
                            if (executed == RetrievalStrategy.HYBRID_RERANK) executed = RetrievalStrategy.HYBRID;
                        }
                    } else {
                        notes.add("No model configured for reranking; showing fused order");
                        if (executed == RetrievalStrategy.HYBRID_RERANK) executed = RetrievalStrategy.HYBRID;
                    }
                }
            }
        }
        if (hits.size() > k) hits = hits.subList(0, k);
        t.put("total", ms(start));
        return new Result(strategy, executed, hits, t, notes, embedder, rerankTokens);
    }

    public static Map<String, Object> view(Result r) {
        List<Map<String, Object>> hits = new ArrayList<>();
        for (ScoredChunk h : r.hits()) {
            hits.add(Maps.of("rank", h.rank(), "score", Math.round(h.score() * 10000) / 10000.0, "chunkId", h.chunk().id(),
                    "documentId", h.chunk().docId(), "title", h.chunk().title(), "section", h.chunk().metadata().get("section"),
                    "kind", h.chunk().metadata().get("kind"), "text", h.chunk().text()));
        }
        return Maps.of("requested", r.requested(), "executed", r.executed(), "stageMillis", r.stageMillis(), "notes", r.notes(),
                "embedder", r.embedder(), "rerankTokens", r.rerankTokens(), "hits", hits);
    }

    private static double ms(long s) {
        return Math.round((System.nanoTime() - s) / 10_000.0) / 100.0;
    }

}
