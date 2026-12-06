package com.codeatlas.gateway.provider;

import com.codeatlas.engine.json.Json;

import java.net.URI;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * AWS Bedrock Runtime Converse API, signed with SigV4 (access key id + secret from settings).
 * Streaming uses the non-streaming call and emits the full text once (ConverseStream uses a binary event stream).
 */
public class BedrockProvider implements LlmProvider {

    private final Http http;
    private final String defaultModel;

    public BedrockProvider(Http http, String defaultModel) {
        this.http = http;
        this.defaultModel = defaultModel;
    }

    @Override
    public String id() {
        return "bedrock";
    }

    @Override
    public String defaultChatModel() {
        return defaultModel;
    }

    private String region(ProviderSettings s) {
        return s.region() == null || s.region().isBlank() ? "us-east-1" : s.region();
    }

    @Override
    public ChatResult chat(ProviderSettings s, ChatCall c) {
        if (s.apiKey() == null || s.secretKey() == null || s.apiKey().isBlank() || s.secretKey().isBlank()) {
            throw new ProviderException("bedrock AWS credentials are not configured", 401, false);
        }
        String model = c.model() != null ? c.model() : (s.chatModel() != null && !s.chatModel().isBlank() ? s.chatModel() : defaultModel);
        String host = "bedrock-runtime." + region(s) + ".amazonaws.com";
        URI uri = URI.create("https://" + host + "/model/" + AwsSigV4.encode(model) + "/converse");
        Map<String, Object> body = new LinkedHashMap<>();
        List<Object> msgs = new ArrayList<>();
        for (ChatCall.Msg m : c.messages()) msgs.add(Map.of("role", m.role(), "content", List.of(Map.of("text", m.content()))));
        body.put("messages", msgs);
        String sys = c.system() == null ? "" : c.system();
        if (c.json()) sys += "\nRespond with a single valid JSON object and nothing else.";
        if (!sys.isBlank()) body.put("system", List.of(Map.of("text", sys.strip())));
        body.put("inferenceConfig", Map.of("maxTokens", c.maxTokens(), "temperature", c.temperature()));
        String json = Json.write(body);
        Map<String, String> headers = AwsSigV4.sign(s.apiKey(), s.secretKey(), region(s), "bedrock", uri, json, ZonedDateTime.now());
        Map<String, Object> r = Json.parseObject(http.postJson("bedrock", uri.toString(), headers, json));
        StringBuilder sb = new StringBuilder();
        Map<String, Object> output = r.get("output") instanceof Map<?, ?> ? Json.obj(r.get("output")) : Map.of();
        if (output.get("message") instanceof Map<?, ?> msg) {
            for (Object block : Json.arr(Json.obj(msg).get("content"))) {
                Object t = Json.obj(block).get("text");
                if (t != null) sb.append(t);
            }
        }
        Map<String, Object> u = r.get("usage") instanceof Map<?, ?> ? Json.obj(r.get("usage")) : Map.of();
        return new ChatResult(sb.toString(), (long) Json.num(u, "inputTokens", 0), (long) Json.num(u, "outputTokens", 0), model, u.isEmpty());
    }

    @Override
    public void ping(ProviderSettings s) {
        chat(s, new ChatCall(null, null, List.of(new ChatCall.Msg("user", "Reply with OK")), 0, 5, false));
    }
}
