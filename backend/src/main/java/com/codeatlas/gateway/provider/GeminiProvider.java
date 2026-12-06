package com.codeatlas.gateway.provider;

import com.codeatlas.engine.json.Json;
import com.codeatlas.engine.rag.Embedder;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Google Gemini API (generativelanguage.googleapis.com, v1beta): generateContent, streamGenerateContent, batchEmbedContents. */
public class GeminiProvider implements LlmProvider {

    private static final String BASE = "https://generativelanguage.googleapis.com/v1beta";
    private final Http http;
    private final String defaultModel;
    private final String defaultEmbeddingModel;

    public GeminiProvider(Http http, String defaultModel, String defaultEmbeddingModel) {
        this.http = http;
        this.defaultModel = defaultModel;
        this.defaultEmbeddingModel = defaultEmbeddingModel;
    }

    @Override
    public String id() {
        return "gemini";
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
        return s.baseUrl() == null || s.baseUrl().isBlank() ? BASE : s.baseUrl().replaceAll("/$", "");
    }

    Map<String, String> headers(ProviderSettings s) {
        if (s.apiKey() == null || s.apiKey().isBlank()) throw new ProviderException("gemini API key is not configured", 401, false);
        return Map.of("x-goog-api-key", s.apiKey());
    }

    Map<String, Object> body(ChatCall c) {
        Map<String, Object> b = new LinkedHashMap<>();
        if (c.system() != null && !c.system().isBlank()) b.put("systemInstruction", Map.of("parts", List.of(Map.of("text", c.system()))));
        List<Object> contents = new ArrayList<>();
        for (ChatCall.Msg m : c.messages()) {
            contents.add(Map.of("role", m.role().equals("assistant") ? "model" : "user", "parts", List.of(Map.of("text", m.content()))));
        }
        b.put("contents", contents);
        Map<String, Object> gen = new LinkedHashMap<>();
        gen.put("temperature", c.temperature());
        gen.put("maxOutputTokens", c.maxTokens());
        if (c.json()) gen.put("responseMimeType", "application/json");
        b.put("generationConfig", gen);
        return b;
    }

    @Override
    public ChatResult chat(ProviderSettings s, ChatCall c) {
        String model = model(s, c);
        Map<String, Object> r = Json.parseObject(http.postJson("gemini", base(s) + "/models/" + model + ":generateContent", headers(s), Json.write(body(c))));
        StringBuilder text = new StringBuilder();
        appendText(r, text);
        if (text.isEmpty()) {
            String reason = blockReason(r);
            if (reason != null) throw new ProviderException("gemini returned no text (" + reason + ")", 422, false);
        }
        long[] u = usage(r);
        return new ChatResult(text.toString(), u[0], u[1], Json.str(r, "modelVersion", model), u[0] < 0);
    }

    @Override
    public ChatResult stream(ProviderSettings s, ChatCall c, Consumer<String> onDelta) {
        String model = model(s, c);
        StringBuilder all = new StringBuilder();
        long[] usage = {0, 0};
        http.postSse("gemini", base(s) + "/models/" + model + ":streamGenerateContent?alt=sse", headers(s), Json.write(body(c)), data -> {
            Map<String, Object> ev = Json.parseObject(data);
            StringBuilder t = new StringBuilder();
            appendText(ev, t);
            if (!t.isEmpty()) {
                all.append(t);
                onDelta.accept(t.toString());
            }
            long[] u = usage(ev);
            if (u[0] >= 0) {
                usage[0] = u[0];
                usage[1] = u[1];
            }
        });
        return new ChatResult(all.toString(), usage[0], usage[1], model, false);
    }

    private String model(ProviderSettings s, ChatCall c) {
        return c.model() != null ? c.model() : (s.chatModel() != null && !s.chatModel().isBlank() ? s.chatModel() : defaultModel);
    }

    static void appendText(Map<String, Object> r, StringBuilder sb) {
        for (Object cand : Json.arr(r.get("candidates"))) {
            Object content = Json.obj(cand).get("content");
            if (!(content instanceof Map<?, ?>)) continue;
            for (Object p : Json.arr(Json.obj(content).get("parts"))) {
                Map<String, Object> part = Json.obj(p);
                if (Boolean.TRUE.equals(part.get("thought"))) continue; // never surface model thoughts
                if (part.get("text") != null) sb.append(part.get("text"));
            }
            break;
        }
    }

    static String blockReason(Map<String, Object> r) {
        if (r.get("promptFeedback") instanceof Map<?, ?> pf && pf.get("blockReason") != null) return "blocked: " + pf.get("blockReason");
        for (Object cand : Json.arr(r.get("candidates"))) {
            Object fr = Json.obj(cand).get("finishReason");
            if (fr != null && !"STOP".equals(fr)) return "finishReason " + fr;
        }
        return null;
    }

    static long[] usage(Map<String, Object> r) {
        if (!(r.get("usageMetadata") instanceof Map<?, ?> um)) return new long[]{-1, -1};
        Map<String, Object> u = Json.obj(um);
        long in = (long) Json.num(u, "promptTokenCount", 0);
        // thinking tokens are billed as output tokens
        long out = (long) Json.num(u, "candidatesTokenCount", 0) + (long) Json.num(u, "thoughtsTokenCount", 0);
        return new long[]{in, out};
    }

    @Override
    public boolean supportsEmbeddings(ProviderSettings s) {
        return true;
    }

    @Override
    public List<float[]> embed(ProviderSettings s, List<String> texts, int dims, boolean query) {
        String model = s.embeddingModel() != null && !s.embeddingModel().isBlank() ? s.embeddingModel() : defaultEmbeddingModel;
        List<Object> reqs = new ArrayList<>();
        for (String t : texts) {
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("model", "models/" + model);
            r.put("content", Map.of("parts", List.of(Map.of("text", t))));
            r.put("outputDimensionality", dims);
            r.put("taskType", query ? "RETRIEVAL_QUERY" : "RETRIEVAL_DOCUMENT");
            reqs.add(r);
        }
        Map<String, Object> resp = Json.parseObject(http.postJson("gemini", base(s) + "/models/" + model + ":batchEmbedContents", headers(s),
                Json.write(Map.of("requests", reqs))));
        List<float[]> out = new ArrayList<>();
        for (Object e : Json.arr(resp.get("embeddings"))) {
            List<Object> v = Json.arr(Json.obj(e).get("values"));
            float[] f = new float[v.size()];
            for (int i = 0; i < f.length; i++) f[i] = ((Number) v.get(i)).floatValue();
            if (f.length != dims) throw new ProviderException("gemini embedding has " + f.length + " dims, expected " + dims, 400, false);
            out.add(Embedder.normalize(f)); // reduced-dimension Gemini embeddings must be re-normalised
        }
        if (out.size() != texts.size()) throw new ProviderException("gemini returned " + out.size() + " embeddings for " + texts.size() + " inputs", 502, true);
        return out;
    }

    @Override
    public void ping(ProviderSettings s) {
        http.get("gemini", base(s) + "/models?pageSize=1", headers(s));
    }
}
