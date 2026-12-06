package com.codeatlas.engine.rag;

import java.util.Map;

/** A retrievable unit of text. {@code id} is globally unique; {@code docId} groups chunks of one source. */
public record Chunk(String id, String docId, String title, String text, int position, Map<String, String> metadata) {
    public Chunk {
        metadata = metadata == null ? Map.of() : Map.copyOf(metadata);
    }

    public Chunk(String id, String docId, String title, String text) {
        this(id, docId, title, text, 0, Map.of());
    }
}
