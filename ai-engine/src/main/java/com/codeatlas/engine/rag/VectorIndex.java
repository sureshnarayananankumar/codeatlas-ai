package com.codeatlas.engine.rag;

import java.util.ArrayList;
import java.util.List;

/** Exact (brute force) cosine-similarity index. Production uses pgvector; this backs tests, benchmarks and the CLI. */
public final class VectorIndex {

    private final List<Chunk> chunks = new ArrayList<>();
    private final List<float[]> vectors = new ArrayList<>();

    public synchronized void add(Chunk chunk, float[] vector) {
        chunks.add(chunk);
        vectors.add(vector);
    }

    public int size() {
        return chunks.size();
    }

    public List<ScoredChunk> search(float[] query, int k) {
        record Hit(int idx, double score) {
        }
        List<Hit> hits = new ArrayList<>(chunks.size());
        for (int i = 0; i < chunks.size(); i++) {
            hits.add(new Hit(i, Embedder.cosine(query, vectors.get(i))));
        }
        hits.sort((a, b) -> a.score() == b.score() ? Integer.compare(a.idx(), b.idx()) : Double.compare(b.score(), a.score()));
        List<ScoredChunk> out = new ArrayList<>();
        for (int i = 0; i < Math.min(k, hits.size()); i++) {
            out.add(new ScoredChunk(chunks.get(hits.get(i).idx()), hits.get(i).score(), i + 1));
        }
        return out;
    }
}
