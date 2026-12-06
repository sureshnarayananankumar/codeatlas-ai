package com.codeatlas.engine.rag;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/** Okapi BM25 inverted index (k1 = 1.2, b = 0.75 by default). Thread-safe for concurrent reads after build. */
public final class Bm25Index {

    private final double k1;
    private final double b;
    private final List<Chunk> docs = new ArrayList<>();
    private final List<Integer> lengths = new ArrayList<>();
    private final Map<String, Map<Integer, Integer>> postings = new HashMap<>();
    private long totalLength;

    public Bm25Index() {
        this(1.2, 0.75);
    }

    public Bm25Index(double k1, double b) {
        this.k1 = k1;
        this.b = b;
    }

    public synchronized void add(Chunk chunk) {
        int id = docs.size();
        docs.add(chunk);
        List<String> toks = Tokenizer.tokenize(chunk.title() + " " + chunk.text());
        lengths.add(toks.size());
        totalLength += toks.size();
        for (String t : toks) {
            postings.computeIfAbsent(t, k -> new HashMap<>()).merge(id, 1, Integer::sum);
        }
    }

    public void addAll(List<Chunk> chunks) {
        chunks.forEach(this::add);
    }

    public int size() {
        return docs.size();
    }

    public List<ScoredChunk> search(String query, int k) {
        if (docs.isEmpty()) return List.of();
        double avgdl = (double) totalLength / docs.size();
        Map<Integer, Double> scores = new HashMap<>();
        for (String term : new java.util.LinkedHashSet<>(Tokenizer.tokenize(query))) {
            Map<Integer, Integer> plist = postings.get(term);
            if (plist == null) continue;
            double idf = Math.log(1 + (docs.size() - plist.size() + 0.5) / (plist.size() + 0.5));
            for (var e : plist.entrySet()) {
                double tf = e.getValue();
                double dl = lengths.get(e.getKey());
                double s = idf * (tf * (k1 + 1)) / (tf + k1 * (1 - b + b * dl / avgdl));
                scores.merge(e.getKey(), s, Double::sum);
            }
        }
        return topK(scores, k);
    }

    private List<ScoredChunk> topK(Map<Integer, Double> scores, int k) {
        PriorityQueue<Map.Entry<Integer, Double>> pq = new PriorityQueue<>(
                (a, c) -> a.getValue().equals(c.getValue()) ? Integer.compare(c.getKey(), a.getKey()) : Double.compare(a.getValue(), c.getValue()));
        for (var e : scores.entrySet()) {
            pq.offer(e);
            if (pq.size() > k) pq.poll();
        }
        List<Map.Entry<Integer, Double>> list = new ArrayList<>(pq);
        list.sort((a, c) -> a.getValue().equals(c.getValue()) ? Integer.compare(a.getKey(), c.getKey()) : Double.compare(c.getValue(), a.getValue()));
        List<ScoredChunk> out = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            out.add(new ScoredChunk(docs.get(list.get(i).getKey()), list.get(i).getValue(), i + 1));
        }
        return out;
    }
}
