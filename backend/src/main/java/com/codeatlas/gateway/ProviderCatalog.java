package com.codeatlas.gateway;

import com.codeatlas.gateway.provider.LlmProvider;

import java.util.Collection;
import java.util.Map;

/** Registry of provider adapters by id (gemini, openai, anthropic, openrouter, ollama, bedrock). */
public record ProviderCatalog(Map<String, LlmProvider> byId) {

    public LlmProvider get(String id) {
        return byId.get(id);
    }

    public Collection<LlmProvider> all() {
        return byId.values();
    }
}
