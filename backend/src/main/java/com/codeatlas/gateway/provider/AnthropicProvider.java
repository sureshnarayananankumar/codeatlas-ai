package com.codeatlas.gateway.provider;

import com.codeatlas.engine.json.Json;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Anthropic Messages API. JSON mode is requested through the system prompt (the API has no json flag). */
public class AnthropicProvider implements LlmProvider {

    private static final String BASE = "https://api.anthropic.com/v1";
    private final Http http;
    private final String defaultModel;

    public AnthropicProvider(Http http, String defaultModel) {
        this.http = http;
        this.defaultModel = defaultModel;
    }

    @Override
    public String id() {
        return "anthropic";
    }

    @Override
    public String defaultChatModel() {
        return defaultModel;
    }

    String base(ProviderSettings s) {
        return s.baseUrl() == null || s.baseUrl().isBlank() ? BASE : s.baseUrl().replaceAll("/$", "");
    }

    Map<String, String> headers(ProviderSettings s) {
        if (s.apiKey() == null || s.apiKey().isBlank()) throw new ProviderException("anthropic API key is not configured", 401, false);
        return Map.of("x-api-key", s.apiKey(), "anthropic-version", "2023-06-01");
    }

    Map<String, Object> body(ProviderSettings s, ChatCall c, boolean stream) {
        Map<String, Object> b = new LinkedHashMap<>();
        b.put("model", c.model() != null ? c.model() : (s.chatModel() != null && !s.chatModel().isBlank() ? s.chatModel() : defaultModel));
        b.put("max_tokens", c.maxTokens());
        b.put("temperature", c.temperature());
        String sys = c.system() == null ? "" : c.system();
        if (c.json()) sys = sys + "\nRespond with a single valid JSON object and nothing else.";
        if (!sys.isBlank()) b.put("system", sys.strip());
        List<Object> msgs = new ArrayList<>();
        for (ChatCall.Msg m : c.messages()) msgs.add(Map.of("role", m.role(), "content", m.content()));
        b.put("messages", msgs);
        if (stream) b.put("stream", true);
        return b;
    }

    @Override
    public ChatResult chat(ProviderSettings s, ChatCall c) {
        Map<String, Object> body = body(s, c, false);
        Map<String, Object> r = Json.parseObject(http.postJson("anthropic", base(s) + "/messages", headers(s), Json.write(body)));
        StringBuilder sb = new StringBuilder();
        for (Object block : Json.arr(r.get("content"))) {
            Map<String, Object> bl = Json.obj(block);
            if ("text".equals(bl.get("type"))) sb.append(bl.get("text"));
        }
        Map<String, Object> u = r.get("usage") instanceof Map<?, ?> ? Json.obj(r.get("usage")) : Map.of();
        return new ChatResult(sb.toString(), (long) Json.num(u, "input_tokens", 0), (long) Json.num(u, "output_tokens", 0),
                Json.str(r, "model", body.get("model").toString()), u.isEmpty());
    }

    @Override
    public ChatResult stream(ProviderSettings s, ChatCall c, Consumer<String> onDelta) {
        Map<String, Object> body = body(s, c, true);
        StringBuilder sb = new StringBuilder();
        long[] usage = {0, 0};
        http.postSse("anthropic", base(s) + "/messages", headers(s), Json.write(body), data -> {
            Map<String, Object> ev = Json.parseObject(data);
            switch (Json.str(ev, "type", "")) {
                case "message_start" -> {
                    Map<String, Object> msg = Json.obj(ev.get("message"));
                    if (msg.get("usage") instanceof Map<?, ?> u) usage[0] = (long) Json.num(Json.obj(u), "input_tokens", 0);
                }
                case "content_block_delta" -> {
                    Map<String, Object> d = Json.obj(ev.get("delta"));
                    if ("text_delta".equals(d.get("type"))) {
                        String t = Json.str(d, "text", "");
                        sb.append(t);
                        onDelta.accept(t);
                    }
                }
                case "message_delta" -> {
                    if (ev.get("usage") instanceof Map<?, ?> u) usage[1] = (long) Json.num(Json.obj(u), "output_tokens", 0);
                }
                case "error" -> throw new ProviderException("anthropic stream error: " + ev.get("error"), 502, true);
                default -> {
                }
            }
        });
        return new ChatResult(sb.toString(), usage[0], usage[1], body.get("model").toString(), false);
    }

    @Override
    public void ping(ProviderSettings s) {
        http.get("anthropic", base(s) + "/models?limit=1", headers(s));
    }
}
