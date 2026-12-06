package com.codeatlas.engine.eval;

import com.codeatlas.engine.json.Json;
import com.codeatlas.engine.rag.Chunk;
import com.codeatlas.engine.rag.Chunker;
import com.codeatlas.engine.rag.ContextCompressor;
import com.codeatlas.engine.rag.HashingEmbedder;
import com.codeatlas.engine.rag.HybridRetriever;
import com.codeatlas.engine.rag.Reranker;
import com.codeatlas.engine.rag.RetrievalStrategy;
import com.codeatlas.engine.rag.ScoredChunk;
import com.codeatlas.engine.rag.Tokenizer;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Reproducible retrieval benchmark.
 *
 * <pre>
 *   prepare &lt;datasetDir&gt; &lt;outDir&gt;               writes chunks.json (input for the embedding script)
 *   run     &lt;datasetDir&gt; &lt;artifactsDir&gt; &lt;outDir&gt;  writes results.json and results.md
 * </pre>
 *
 * The run phase uses embeddings and cross-encoder scores produced by {@code ai-engine/scripts/embed.py}
 * (sentence-transformers). If they are absent, the deterministic local hashing embedder is used and the
 * report says so explicitly; the reranked strategy is then skipped instead of being faked.
 */
public final class BenchmarkRunner {

    private static final int K = 5;
    private static final int POOL = 20;
    private static final int LATENCY_REPEATS = 5;

    private BenchmarkRunner() {
    }

    public static void main(String[] args) throws IOException {
        if (args.length >= 2 && args[0].equals("prepare")) {
            prepare(Path.of(args[1]), Path.of(args.length > 2 ? args[2] : "."));
        } else if (args.length >= 4 && args[0].equals("run")) {
            Map<String, Object> results = run(Path.of(args[1]), Path.of(args[2]));
            Path out = Path.of(args[3]);
            Files.createDirectories(out);
            Files.writeString(out.resolve("results.json"), Json.pretty(results), StandardCharsets.UTF_8);
            Files.writeString(out.resolve("results.md"), markdown(results), StandardCharsets.UTF_8);
            System.out.println(markdown(results));
        } else {
            System.err.println("usage: prepare <datasetDir> <outDir> | run <datasetDir> <artifactsDir> <outDir>");
            System.exit(2);
        }
    }

    public static List<Chunk> chunks(Path datasetDir) throws IOException {
        List<Chunk> out = new ArrayList<>();
        Chunker chunker = new Chunker(160, 24);
        for (Object o : Json.arr(Json.parse(Files.readString(datasetDir.resolve("corpus.json"))))) {
            Map<String, Object> d = Json.obj(o);
            out.addAll(chunker.chunk(Json.str(d, "id", ""), Json.str(d, "title", ""), Json.str(d, "text", ""), false));
        }
        return out;
    }

    static void prepare(Path datasetDir, Path outDir) throws IOException {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Chunk c : chunks(datasetDir)) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", c.id());
            m.put("docId", c.docId());
            m.put("text", c.title() + "\n" + c.text());
            rows.add(m);
        }
        Files.createDirectories(outDir);
        Files.writeString(outDir.resolve("chunks.json"), Json.pretty(rows), StandardCharsets.UTF_8);
        System.out.println("Wrote " + rows.size() + " chunks to " + outDir.resolve("chunks.json"));
    }

    record Query(String id, String text, Set<String> relevant, String type) {
    }

    public static Map<String, Object> run(Path datasetDir, Path artifactsDir) throws IOException {
        List<Chunk> chunks = chunks(datasetDir);
        List<Query> queries = new ArrayList<>();
        for (Object o : Json.arr(Json.parse(Files.readString(datasetDir.resolve("queries.json"))))) {
            Map<String, Object> q = Json.obj(o);
            Set<String> rel = new LinkedHashSet<>();
            for (Object r : Json.arr(q.get("relevant"))) rel.add(r.toString());
            queries.add(new Query(Json.str(q, "id", ""), Json.str(q, "query", ""), rel, Json.str(q, "type", "general")));
        }

        Path embPath = artifactsDir.resolve("embeddings.json");
        Path rrPath = artifactsDir.resolve("rerank_scores.json");
        Map<String, float[]> chunkVec = new HashMap<>();
        Map<String, float[]> queryVec = new HashMap<>();
        Map<String, Object> embMeta = new LinkedHashMap<>();
        String embedderName;
        if (Files.exists(embPath)) {
            Map<String, Object> e = Json.parseObject(Files.readString(embPath));
            embedderName = Json.str(e, "model", "unknown");
            Json.obj(e.get("chunks")).forEach((k, v) -> chunkVec.put(k, toVec(v)));
            Json.obj(e.get("queries")).forEach((k, v) -> queryVec.put(k, toVec(v)));
            embMeta.put("queryEmbeddingP50Ms", e.get("queryEmbedP50Ms"));
            embMeta.put("queryEmbeddingP95Ms", e.get("queryEmbedP95Ms"));
            embMeta.put("hardware", e.get("hardware"));
        } else {
            HashingEmbedder h = new HashingEmbedder(512);
            embedderName = h.name();
            for (Chunk c : chunks) chunkVec.put(c.id(), h.embed(c.title() + "\n" + c.text()));
            for (Query q : queries) queryVec.put(q.id(), h.embed(q.text()));
        }

        Reranker reranker = null;
        String rerankerName = null;
        Map<String, Object> rrMeta = new LinkedHashMap<>();
        if (Files.exists(rrPath)) {
            Map<String, Object> r = Json.parseObject(Files.readString(rrPath));
            rerankerName = Json.str(r, "model", "unknown");
            Map<String, Map<String, Double>> table = new HashMap<>();
            Json.obj(r.get("scores")).forEach((qid, m) -> {
                Map<String, Double> inner = new HashMap<>();
                Json.obj(m).forEach((cid, s) -> inner.put(cid, ((Number) s).doubleValue()));
                table.put(qid, inner);
            });
            rrMeta.put("rerankInferenceP50MsPerQuery", r.get("rerankP50MsPerQuery"));
            rrMeta.put("rerankInferenceP95MsPerQuery", r.get("rerankP95MsPerQuery"));
            final String rn = rerankerName;
            final Map<String, String> textToQid = new HashMap<>();
            for (Query q : queries) textToQid.put(q.text(), q.id());
            reranker = new Reranker() {
                @Override
                public double score(String query, Chunk chunk) {
                    Map<String, Double> m = table.get(textToQid.get(query));
                    return m == null ? Double.NEGATIVE_INFINITY : m.getOrDefault(chunk.id(), Double.NEGATIVE_INFINITY);
                }

                @Override
                public String name() {
                    return rn;
                }
            };
        }

        Map<String, float[]> qv = queryVec;
        Map<String, String> textToQid = new HashMap<>();
        for (Query q : queries) textToQid.put(q.text(), q.id());
        HybridRetriever retriever = new HybridRetriever(text -> qv.get(textToQid.get(text)), reranker, POOL);
        for (Chunk c : chunks) {
            float[] v = chunkVec.get(c.id());
            if (v == null) throw new IllegalStateException("Missing embedding for chunk " + c.id() + " - rerun embed.py");
            retriever.add(c, v);
        }

        List<RetrievalStrategy> strategies = new ArrayList<>(List.of(RetrievalStrategy.BM25, RetrievalStrategy.VECTOR, RetrievalStrategy.HYBRID));
        if (reranker != null) strategies.add(RetrievalStrategy.HYBRID_RERANK);

        // warm-up (JIT) so latency numbers reflect steady state
        for (int i = 0; i < 3; i++) for (Query q : queries) for (RetrievalStrategy s : strategies) retriever.search(q.text(), s, POOL);

        List<Map<String, Object>> rows = new ArrayList<>();
        Map<String, Object> perQuery = new LinkedHashMap<>();
        for (RetrievalStrategy s : strategies) {
            List<Double> recall = new ArrayList<>(), precision = new ArrayList<>(), mrr = new ArrayList<>(), ndcg = new ArrayList<>();
            List<Double> latency = new ArrayList<>(), ctxTokens = new ArrayList<>(), compressedTokens = new ArrayList<>();
            Map<String, List<Double>> recallByType = new LinkedHashMap<>();
            List<Map<String, Object>> qrows = new ArrayList<>();
            for (Query q : queries) {
                HybridRetriever.Result res = retriever.search(q.text(), s, POOL);
                for (int i = 0; i < LATENCY_REPEATS; i++) {
                    latency.add(retriever.search(q.text(), s, POOL).stageMillis().get("total"));
                }
                List<String> docs = dedupeDocs(res.hits());
                double r5 = RetrievalMetrics.recallAtK(docs, q.relevant(), K);
                recall.add(r5);
                precision.add(RetrievalMetrics.precisionAtK(docs, q.relevant(), K));
                mrr.add(RetrievalMetrics.reciprocalRank(docs, q.relevant()));
                ndcg.add(RetrievalMetrics.ndcgAtK(docs, q.relevant(), 10));
                recallByType.computeIfAbsent(q.type(), k -> new ArrayList<>()).add(r5);
                List<ScoredChunk> top = res.hits().subList(0, Math.min(K, res.hits().size()));
                int tokens = top.stream().mapToInt(h -> Tokenizer.estimateTokens(h.chunk().text())).sum();
                ctxTokens.add((double) tokens);
                compressedTokens.add((double) ContextCompressor.compress(q.text(), top, 10_000).tokensAfter());
                Map<String, Object> qr = new LinkedHashMap<>();
                qr.put("query", q.id());
                qr.put("recall@5", r5);
                qr.put("top5Docs", docs.subList(0, Math.min(K, docs.size())));
                qrows.add(qr);
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("strategy", s.name());
            row.put("recall@5", Stats.round(Stats.mean(recall), 4));
            row.put("precision@5", Stats.round(Stats.mean(precision), 4));
            row.put("mrr", Stats.round(Stats.mean(mrr), 4));
            row.put("ndcg@10", Stats.round(Stats.mean(ndcg), 4));
            row.put("p50LatencyMs", Stats.round(Stats.percentile(latency, 50), 3));
            row.put("p95LatencyMs", Stats.round(Stats.percentile(latency, 95), 3));
            row.put("avgContextTokensTop5", Stats.round(Stats.mean(ctxTokens), 1));
            row.put("avgCompressedTokensTop5", Stats.round(Stats.mean(compressedTokens), 1));
            Map<String, Object> byType = new LinkedHashMap<>();
            recallByType.forEach((k, v) -> byType.put(k, Stats.round(Stats.mean(v), 4)));
            row.put("recall@5ByQueryType", byType);
            rows.add(row);
            perQuery.put(s.name(), qrows);
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("generatedAt", Instant.now().toString());
        out.put("dataset", Map.of(
                "documents", chunks.stream().map(Chunk::docId).distinct().count(),
                "chunks", chunks.size(),
                "queries", queries.size(),
                "source", "synthetic (tests/benchmarks/dataset), hand-labelled relevance"));
        out.put("config", Map.of(
                "k", K, "candidatePool", POOL, "rrfK", 60, "chunkTokens", 160, "chunkOverlap", 24,
                "embedder", embedderName,
                "reranker", rerankerName == null ? "not available (embed.py not run) - strategy skipped" : rerankerName,
                "latencyNote", "In-process retrieval latency over " + LATENCY_REPEATS + " repeats/query after warm-up; "
                        + "excludes model inference, which is reported separately."));
        out.put("modelInference", Map.of("embedding", embMeta, "rerank", rrMeta));
        out.put("results", rows);
        out.put("answerQuality", Map.of(
                "status", "not measured by this offline job",
                "reason", "Answer relevancy, faithfulness and citation precision/recall need an LLM. They are measured by the "
                        + "backend evaluation endpoint (POST /api/eval/runs) against the configured provider."));
        out.put("perQuery", perQuery);
        return out;
    }

    private static List<String> dedupeDocs(List<ScoredChunk> hits) {
        LinkedHashSet<String> s = new LinkedHashSet<>();
        for (ScoredChunk h : hits) s.add(h.chunk().docId());
        return new ArrayList<>(s);
    }

    private static float[] toVec(Object o) {
        List<Object> l = Json.arr(o);
        float[] v = new float[l.size()];
        for (int i = 0; i < v.length; i++) v[i] = ((Number) l.get(i)).floatValue();
        return v;
    }

    @SuppressWarnings("unchecked")
    public static String markdown(Map<String, Object> r) {
        StringBuilder sb = new StringBuilder();
        Map<String, Object> cfg = (Map<String, Object>) r.get("config");
        Map<String, Object> ds = (Map<String, Object>) r.get("dataset");
        sb.append("# Retrieval benchmark\n\n");
        sb.append("Generated: ").append(r.get("generatedAt")).append("  \n");
        sb.append("Dataset: ").append(ds.get("documents")).append(" documents, ").append(ds.get("chunks")).append(" chunks, ")
                .append(ds.get("queries")).append(" queries (").append(ds.get("source")).append(")  \n");
        sb.append("Embedder: ").append(cfg.get("embedder")).append("  \n");
        sb.append("Reranker: ").append(cfg.get("reranker")).append("\n\n");
        sb.append("| Strategy | Recall@5 | Precision@5 | MRR | nDCG@10 | P50 ms | P95 ms | Ctx tokens (top5) |\n");
        sb.append("|---|---|---|---|---|---|---|---|\n");
        for (Object o : (List<Object>) r.get("results")) {
            Map<String, Object> m = (Map<String, Object>) o;
            sb.append("| ").append(m.get("strategy")).append(" | ").append(m.get("recall@5")).append(" | ").append(m.get("precision@5"))
                    .append(" | ").append(m.get("mrr")).append(" | ").append(m.get("ndcg@10")).append(" | ").append(m.get("p50LatencyMs"))
                    .append(" | ").append(m.get("p95LatencyMs")).append(" | ").append(m.get("avgContextTokensTop5")).append(" |\n");
        }
        sb.append("\n").append(cfg.get("latencyNote")).append("\n");
        return sb.toString();
    }
}
