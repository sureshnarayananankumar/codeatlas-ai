package com.codeatlas.engine.rag;

/** The four strategies the platform exposes and benchmarks. */
public enum RetrievalStrategy {
    BM25, VECTOR, HYBRID, HYBRID_RERANK;

    public static RetrievalStrategy parse(String s) {
        if (s == null || s.isBlank()) return HYBRID_RERANK;
        return valueOf(s.trim().toUpperCase().replace('-', '_').replace(' ', '_'));
    }
}
