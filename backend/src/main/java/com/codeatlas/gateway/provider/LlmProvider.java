package com.codeatlas.gateway.provider;

import java.util.List;
import java.util.function.Consumer;

/** A model vendor adapter. Implementations are stateless and thread-safe. */
public interface LlmProvider {

    String id();

    String defaultChatModel();

    default String defaultEmbeddingModel() {
        return null;
    }

    ChatResult chat(ProviderSettings s, ChatCall call);

    /** Streams text deltas to {@code onDelta}; returns the final result with usage. Default: non-streaming. */
    default ChatResult stream(ProviderSettings s, ChatCall call, Consumer<String> onDelta) {
        ChatResult r = chat(s, call);
        onDelta.accept(r.text());
        return r;
    }

    default boolean supportsEmbeddings(ProviderSettings s) {
        return false;
    }

    /** Returns L2-normalised vectors with {@code dims} dimensions. */
    default List<float[]> embed(ProviderSettings s, List<String> texts, int dims, boolean query) {
        throw new ProviderException(id() + " does not provide embeddings", 400, false);
    }

    /** Cheap authenticated call used for health checks; throws on failure. */
    void ping(ProviderSettings s);
}
