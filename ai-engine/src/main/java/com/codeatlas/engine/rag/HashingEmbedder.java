package com.codeatlas.engine.rag;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Deterministic, offline feature-hashing embedder (word unigrams + character trigrams, signed hashing).
 * <p>
 * This is a <b>lexical</b> fallback so the platform works without a cloud embedding provider. It is
 * clearly labelled in the UI and is never reported as a semantic model in benchmarks.
 */
public final class HashingEmbedder implements Embedder {

    private final int dims;

    public HashingEmbedder(int dims) {
        this.dims = dims;
    }

    @Override
    public float[] embed(String text) {
        float[] v = new float[dims];
        List<String> toks = Tokenizer.tokenize(text);
        for (String t : toks) {
            add(v, "w:" + t, 1.0f);
            String padded = "^" + t + "$";
            for (int i = 0; i + 3 <= padded.length(); i++) {
                add(v, "c:" + padded.substring(i, i + 3), 0.35f);
            }
        }
        return Embedder.normalize(v);
    }

    private void add(float[] v, String feature, float w) {
        int h = murmur(feature.getBytes(StandardCharsets.UTF_8));
        int idx = Math.floorMod(h, dims);
        v[idx] += ((h >>> 31) == 0 ? w : -w);
    }

    private static int murmur(byte[] data) {
        int h = 0x9747b28c;
        for (byte b : data) {
            h ^= b;
            h *= 0x5bd1e995;
            h ^= h >>> 15;
        }
        h ^= h >>> 13;
        h *= 0x5bd1e995;
        h ^= h >>> 15;
        return h;
    }

    @Override
    public int dimensions() {
        return dims;
    }

    @Override
    public String name() {
        return "local-hashing-" + dims + " (lexical fallback)";
    }
}
