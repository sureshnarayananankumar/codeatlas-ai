package com.codeatlas.engine.rag;

/** A chunk with a retrieval score and the 1-based rank it was returned at. */
public record ScoredChunk(Chunk chunk, double score, int rank) {
}
