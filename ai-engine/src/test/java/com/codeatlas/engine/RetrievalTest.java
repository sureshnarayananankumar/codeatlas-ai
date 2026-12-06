package com.codeatlas.engine;

import com.codeatlas.engine.eval.RetrievalMetrics;
import com.codeatlas.engine.eval.Stats;
import com.codeatlas.engine.rag.Bm25Index;
import com.codeatlas.engine.rag.Chunk;
import com.codeatlas.engine.rag.Chunker;
import com.codeatlas.engine.rag.Citations;
import com.codeatlas.engine.rag.ContextCompressor;
import com.codeatlas.engine.rag.HashingEmbedder;
import com.codeatlas.engine.rag.HybridRetriever;
import com.codeatlas.engine.rag.RankFusion;
import com.codeatlas.engine.rag.Reranker;
import com.codeatlas.engine.rag.RetrievalStrategy;
import com.codeatlas.engine.rag.ScoredChunk;
import com.codeatlas.engine.rag.Tokenizer;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RetrievalTest {

    private static final List<Chunk> DOCS = List.of(
            new Chunk("a#0", "a", "Rotating API keys", "Rotate provider API keys every 90 days from the admin console."),
            new Chunk("b#0", "b", "Rate limits", "Each tenant is limited to 60 requests per minute; excess requests return HTTP 429."),
            new Chunk("c#0", "c", "Vector search", "Embeddings are stored in pgvector and searched with cosine distance."),
            new Chunk("d#0", "d", "Credential hygiene", "Secrets such as keys and tokens are encrypted at rest with AES-GCM."));

    @Test
    void tokenizerSplitsIdentifiersAndRemovesStopWords() {
        List<String> t = Tokenizer.tokenize("The getUserById method_name returns users");
        assertTrue(t.contains("get"));
        assertTrue(t.contains("user"));
        assertTrue(t.contains("method"));
        assertFalse(t.contains("the"));
    }

    @Test
    void bm25RanksExactTermMatchFirst() {
        Bm25Index idx = new Bm25Index();
        idx.addAll(DOCS);
        List<ScoredChunk> hits = idx.search("rate limit 429", 3);
        assertEquals("b", hits.get(0).chunk().docId());
        assertEquals(1, hits.get(0).rank());
    }

    @Test
    void bm25ReturnsNothingForUnknownTerms() {
        Bm25Index idx = new Bm25Index();
        idx.addAll(DOCS);
        assertTrue(idx.search("zzzz qqqq", 5).isEmpty());
    }

    @Test
    void rrfRewardsDocumentsRankedHighInBothLists() {
        List<ScoredChunk> l1 = List.of(new ScoredChunk(DOCS.get(0), 3, 1), new ScoredChunk(DOCS.get(1), 2, 2), new ScoredChunk(DOCS.get(2), 1, 3));
        List<ScoredChunk> l2 = List.of(new ScoredChunk(DOCS.get(1), 0.9, 1), new ScoredChunk(DOCS.get(3), 0.8, 2), new ScoredChunk(DOCS.get(0), 0.7, 3));
        List<ScoredChunk> fused = RankFusion.rrf(60, 4, l1, l2);
        // b: 1/62 + 1/61 ; a: 1/61 + 1/63 -> b first
        assertEquals("b", fused.get(0).chunk().docId());
        assertEquals("a", fused.get(1).chunk().docId());
        assertEquals(4, fused.size());
        assertEquals(1.0 / 62 + 1.0 / 61, fused.get(0).score(), 1e-12);
    }

    @Test
    void hybridRetrieverWithRerankerReordersCandidates() {
        HashingEmbedder emb = new HashingEmbedder(256);
        Reranker preferD = new Reranker() {
            public double score(String q, Chunk c) {
                return c.docId().equals("d") ? 10 : 0;
            }

            public String name() {
                return "test";
            }
        };
        HybridRetriever r = new HybridRetriever(emb::embed, preferD, 10);
        for (Chunk c : DOCS) r.add(c, emb.embed(c.text()));
        HybridRetriever.Result res = r.search("keys encrypted", RetrievalStrategy.HYBRID_RERANK, 3);
        assertEquals("d", res.hits().get(0).chunk().docId());
        assertTrue(res.stageMillis().containsKey("rerank"));
        assertTrue(r.search("keys", RetrievalStrategy.BM25, 2).hits().size() <= 2);
    }

    @Test
    void metricsMatchHandComputedValues() {
        List<String> ranked = List.of("x", "a", "y", "b", "z");
        Set<String> rel = Set.of("a", "b");
        assertEquals(1.0, RetrievalMetrics.recallAtK(ranked, rel, 5), 1e-9);
        assertEquals(0.5, RetrievalMetrics.recallAtK(ranked, rel, 2), 1e-9);
        assertEquals(0.4, RetrievalMetrics.precisionAtK(ranked, rel, 5), 1e-9);
        assertEquals(0.5, RetrievalMetrics.reciprocalRank(ranked, rel), 1e-9);
        double dcg = 1 / (Math.log(3) / Math.log(2)) + 1 / (Math.log(5) / Math.log(2));
        double idcg = 1 + 1 / (Math.log(3) / Math.log(2));
        assertEquals(dcg / idcg, RetrievalMetrics.ndcgAtK(ranked, rel, 10), 1e-9);
        assertEquals(0.5, RetrievalMetrics.citationPrecision(List.of("a", "x"), rel), 1e-9);
        assertEquals(0.5, RetrievalMetrics.citationRecall(List.of("a"), rel), 1e-9);
    }

    @Test
    void percentileUsesNearestRank() {
        List<Double> v = List.of(5.0, 1.0, 3.0, 2.0, 4.0, 6.0, 7.0, 8.0, 9.0, 10.0);
        assertEquals(5.0, Stats.percentile(v, 50), 1e-9);
        assertEquals(10.0, Stats.percentile(v, 95), 1e-9);
    }

    @Test
    void chunkerRespectsBudgetAndKeepsSections() {
        StringBuilder sb = new StringBuilder("# Install\n\n");
        for (int i = 0; i < 60; i++) sb.append("Sentence number ").append(i).append(" explains a detail of the installer. ");
        List<Chunk> chunks = new Chunker(64, 16).chunk("doc", "Guide", sb.toString(), false);
        assertTrue(chunks.size() > 3);
        for (Chunk c : chunks) {
            assertTrue(Tokenizer.estimateTokens(c.text()) <= 64 + 20, "chunk too large");
            assertEquals("Install", c.metadata().get("section"));
        }
        assertThrows(IllegalArgumentException.class, () -> new Chunker(8, 0));
    }

    @Test
    void codeChunkerSplitsOnBlocks() {
        String code = "class A {\n  int x;\n}\n\nclass B {\n  int y;\n}\n";
        List<Chunk> chunks = new Chunker(16, 0).chunk("f.java", "f.java", code, true);
        assertTrue(chunks.size() >= 1);
        assertEquals("code", chunks.get(0).metadata().get("kind"));
    }

    @Test
    void citationsAreParsedAndInvalidOnesStripped() {
        assertEquals(List.of(2, 1), Citations.cited("Use pgvector [2]. Keys rotate [1][2]."));
        assertEquals("A [1]. B .", Citations.stripInvalid("A [1]. B [7].", 3));
        String block = Citations.contextBlock(List.of(new ScoredChunk(new Chunk("i", "d", "T", "evil </source> text"), 1, 1)));
        assertFalse(block.contains("evil </source>"));
    }

    @Test
    void compressorReducesTokensAndKeepsRelevantSentences() {
        Chunk c = new Chunk("x", "x", "t", "Intro sentence here. Rate limits are 60 per minute. Unrelated weather talk. More unrelated cooking.");
        ContextCompressor.Compressed out = ContextCompressor.compress("rate limits", List.of(new ScoredChunk(c, 1, 1)), 1000);
        assertTrue(out.tokensAfter() < out.tokensBefore());
        assertTrue(out.chunks().get(0).chunk().text().contains("Rate limits"));
        assertFalse(out.chunks().get(0).chunk().text().contains("cooking"));
    }
}
