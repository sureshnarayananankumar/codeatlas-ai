package com.codeatlas.gateway.provider;

import com.codeatlas.engine.json.Json;
import com.codeatlas.engine.rag.Embedder;
import com.codeatlas.engine.rag.Tokenizer;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Adapter for the OpenAI Chat Completions wire format. Used for OpenAI itself, OpenRouter and Ollama
 * (which exposes an OpenAI-compatible API under /v1).
 */
public class OpenAiCompatibleProvider implements LlmProvider {

    private final String id;
    private final String defaultBaseUrl;
    private final String defaultModel;
    private final String defaultEmbeddingModel;
    private final boolean requiresKey;
    private final Http http;

    public OpenAiCompatibleProvider(String id, String defaultBaseUrl, String defaultModel, String defaultEmbeddingModel,
                                    boolean requiresKey, Http http) {
        this.id = id;
        this.defaultBaseUrl = defaultBaseUrl;
        this.defaultModel = defaultModel;
        this.defaultEmbeddingModel = defaultEmbeddingModel;
        this.requiresKey = requiresKey;
        this.http = http;
    }

    public static OpenAiCompatibleProvider openAi(Http http) {
        return new OpenAiCompatibleProvider("openai", "https://api.openai.com/v1", "gpt-4.1-mini", "text-embedding-3-small", true, http);
    }

    public static OpenAiCompatibleProvider openRouter(Http http) {
        return new OpenAiCompatibleProvider("openrouter", "https://openrouter.ai/api/v1", "openrouter/auto", null, true, http);
    }

    public static OpenAiCompatibleProvider ollama(Http http) {
        return new OpenAiCompatibleProvider("ollama", "http://localhost:11434/v1", "llama3.2", "nomic-embed-text", false, http);
    }

    @Override
    public String id() {
        return id;
    }

    @Override
    public String defaultChatModel() {
        return defaultModel;
    }

    @Override
    public String defaultEmbeddingModel() {
        return defaultEmbeddingModel;
    }

    String base(ProviderSettings s) {
        String b = s.baseUrl() == null || s.baseUrl().isBlank() ? defaultBaseUrl : s.baseUrl().trim();
        return b.endsWith("/") ? b.substring(0, b.length() - 1) : b;
    }

    Map<String, String> headers(ProviderSettings s) {
        Map<String, String> h = new LinkedHashMap<>();
        if (s.apiKey() != null && !s.apiKey().isBlank()) h.put("Authorization", "Bearer " + s.apiKey());
        else if (requiresKey) throw new ProviderException(id + " API key is not configured", 401, false);
        if (id.equals("openrouter")) {
            h.put("HTTP-Referer", "https://github.com/codeatlas-ai");
            h.put("X-Title", "CodeAtlas AI");
        }
        return h;
    }

    Map<String, Object> body(ChatCall c, String model, boolean stream) {
        List<Object> msgs = new ArrayList<>();
        if (c.system() != null && !c.system().isBlank()) msgs.add(Map.of("role", "system", "content", c.system()));
        for (ChatCall.Msg m : c.messages()) msgs.add(Map.of("role", m.role(), "content", m.content()));
        Map<String, Object> b = new LinkedHashMap<>();
        b.put("model", model);
        b.put("messages", msgs);
        b.put("temperature", c.temperature());
        b.put("max_tokens", c.maxTokens());
        if (c.json()) b.put("response_format", Map.of("type", "json_object"));
        if (stream) {
            b.put("stream", true);
            b.put("stream_options", Map.of("include_usage", true));
        }
        return b;
    }

    @Override
    public ChatResult chat(ProviderSettings s, ChatCall c) {
        String model = c.model() != null ? c.model() : (s.chatModel() != null ? s.chatModel() : defaultModel);
        String resp = http.postJson(id, base(s) + "/chat/completions", headers(s), Json.write(body(c, model, false)));
        Map<String, Object> r = Json.parseObject(resp);
        List<Object> choices = Json.arr(r.get("choices"));
        if (choices.isEmpty()) throw new ProviderException(id + " returned no choices", 502, true);
        Map<String, Object> msg = Json.obj(Json.obj(choices.get(0)).get("message"));
        String text = msg.get("content") == null ? "" : msg.get("content").toString();
        Map<String, Object> usage = r.get("usage") instanceof Map<?, ?> ? Json.obj(r.get("usage")) : Map.of();
        boolean est = usage.isEmpty();
        long in = est ? estimateInput(c) : (long) Json.num(usage, "prompt_tokens", 0);
        long out = est ? Tokenizer.estimateTokens(text) : (long) Json.num(usage, "completion_tokens", 0);
        return new ChatResult(text, in, out, Json.str(r, "model", model), est);
    }

    @Override
    public ChatResult stream(ProviderSettings s, ChatCall c, Consumer<String> onDelta) {
        String model = c.model() != null ? c.model() : (s.chatModel() != null ? s.chatModel() : defaultModel);
        StringBuilder text = new StringBuilder();
        long[] usage = {-1, -1};
        String[] actualModel = {model};
        http.postSse(id, base(s) + "/chat/completions", headers(s), Json.write(body(c, model, true)), data -> {
            Map<String, Object> ev = Json.parseObject(data);
            if (ev.get("model") != null) actualModel[0] = ev.get("model").toString();
            for (Object ch : Json.arr(ev.get("choices"))) {
                Object delta = Json.obj(ch).get("delta");
                if (delta instanceof Map<?, ?> d && d.get("content") != null) {
                    String t = d.get("content").toString();
                    if (!t.isEmpty()) {
                        text.append(t);
                        onDelta.accept(t);
                    }
                }
            }
            if (ev.get("usage") instanceof Map<?, ?> u) {
                usage[0] = (long) Json.num(Json.obj(u), "prompt_tokens", 0);
                usage[1] = (long) Json.num(Json.obj(u), "completion_tokens", 0);
            }
        });
        boolean est = usage[0] < 0;
        return new ChatResult(text.toString(), est ? estimateInput(c) : usage[0], est ? Tokenizer.estimateTokens(text.toString()) : usage[1], actualModel[0], est);
    }

    @Override
    public boolean supportsEmbeddings(ProviderSettings s) {
        return defaultEmbeddingModel != null || (s.embeddingModel() != null && !s.embeddingModel().isBlank());
    }

    @Override
    public List<float[]> embed(ProviderSettings s, List<String> texts, int dims, boolean query) {
        String model = s.embeddingModel() != null && !s.embeddingModel().isBlank() ? s.embeddingModel() : defaultEmbeddingModel;
        if (model == null) throw new ProviderException(id + " has no embedding model configured", 400, false);
        Map<String, Object> b = new LinkedHashMap<>();
        b.put("model", model);
        b.put("input", texts);
        if (id.equals("openai")) b.put("dimensions", dims);
        Map<String, Object> r = Json.parseObject(http.postJson(id, base(s) + "/embeddings", headers(s), Json.write(b)));
        List<float[]> out = new ArrayList<>();
        for (Object o : Json.arr(r.get("data"))) {
            List<Object> v = Json.arr(Json.obj(o).get("embedding"));
            if (v.size() != dims) throw new ProviderException(id + " embedding has " + v.size() + " dims, expected " + dims, 400, false);
            float[] f = new float[v.size()];
            for (int i = 0; i < f.length; i++) f[i] = ((Number) v.get(i)).floatValue();
            out.add(Embedder.normalize(f));
        }
        return out;
    }

    @Override
    public void ping(ProviderSettings s) {
        http.get(id, base(s) + "/models", headers(s));
    }

    static long estimateInput(ChatCall c) {
        long n = Tokenizer.estimateTokens(c.system());
        for (ChatCall.Msg m : c.messages()) n += Tokenizer.estimateTokens(m.content()) + 4;
        return n;
    }
}
