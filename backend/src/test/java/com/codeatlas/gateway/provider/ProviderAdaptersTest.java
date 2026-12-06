package com.codeatlas.gateway.provider;

import com.codeatlas.engine.json.Json;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Exercises each adapter's wire format against a local fake server (no network, no keys). */
class ProviderAdaptersTest {

    record Fake(HttpServer server, AtomicReference<String> lastBody, AtomicReference<Map<String, String>> lastHeaders) {
        String url() {
            return "http://127.0.0.1:" + server.getAddress().getPort();
        }
    }

    static Fake fake(int status, String contentType, String response) throws IOException {
        HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        AtomicReference<String> body = new AtomicReference<>();
        AtomicReference<Map<String, String>> headers = new AtomicReference<>();
        s.createContext("/", ex -> {
            body.set(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            Map<String, String> h = new java.util.HashMap<>();
            ex.getRequestHeaders().forEach((k, v) -> h.put(k.toLowerCase(), v.get(0)));
            h.put(":path", ex.getRequestURI().toString());
            headers.set(h);
            byte[] out = response.getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", contentType);
            ex.sendResponseHeaders(status, out.length);
            try (OutputStream os = ex.getResponseBody()) {
                os.write(out);
            }
        });
        s.start();
        return new Fake(s, body, headers);
    }

    final Http http = new Http(Duration.ofSeconds(5));
    final ChatCall call = new ChatCall(null, "Be brief.", List.of(new ChatCall.Msg("user", "Hi")), 0.2, 64, false);

    @Test
    void openAiChatParsesUsageAndSendsSystemMessage() throws Exception {
        Fake f = fake(200, "application/json", "{\"model\":\"gpt-x\",\"choices\":[{\"message\":{\"content\":\"Hello!\"}}],\"usage\":{\"prompt_tokens\":12,\"completion_tokens\":3}}");
        try {
            OpenAiCompatibleProvider p = OpenAiCompatibleProvider.openAi(http);
            ChatResult r = p.chat(new ProviderSettings("openai", "sk-test", f.url(), "gpt-x", null, null, null), call);
            assertEquals("Hello!", r.text());
            assertEquals(12, r.inputTokens());
            assertEquals(3, r.outputTokens());
            assertEquals("Bearer sk-test", f.lastHeaders().get().get("authorization"));
            Map<String, Object> sent = Json.parseObject(f.lastBody().get());
            assertEquals("system", Json.obj(Json.arr(sent.get("messages")).get(0)).get("role"));
            assertEquals("/chat/completions", f.lastHeaders().get().get(":path"));
        } finally {
            f.server().stop(0);
        }
    }

    @Test
    void openAiStreamingAssemblesDeltas() throws Exception {
        String sse = "data: {\"choices\":[{\"delta\":{\"content\":\"Hel\"}}]}\n\n"
                + "data: {\"choices\":[{\"delta\":{\"content\":\"lo\"}}]}\n\n"
                + "data: {\"choices\":[],\"usage\":{\"prompt_tokens\":5,\"completion_tokens\":2}}\n\n"
                + "data: [DONE]\n\n";
        Fake f = fake(200, "text/event-stream", sse);
        try {
            List<String> deltas = new ArrayList<>();
            ChatResult r = OpenAiCompatibleProvider.ollama(http).stream(new ProviderSettings("ollama", null, f.url(), "llama", null, null, null), call, deltas::add);
            assertEquals(List.of("Hel", "lo"), deltas);
            assertEquals("Hello", r.text());
            assertEquals(5, r.inputTokens());
            assertFalse(f.lastHeaders().get().containsKey("authorization"));
        } finally {
            f.server().stop(0);
        }
    }

    @Test
    void rateLimitIsRetryableAndAuthErrorIsNot() throws Exception {
        Fake f = fake(429, "application/json", "{\"error\":\"slow down\"}");
        try {
            ProviderException e = assertThrows(ProviderException.class, () ->
                    OpenAiCompatibleProvider.openRouter(http).chat(new ProviderSettings("openrouter", "k", f.url(), "m", null, null, null), call));
            assertTrue(e.retryable());
            assertEquals(429, e.status());
        } finally {
            f.server().stop(0);
        }
        Fake g = fake(401, "application/json", "{\"error\":\"bad key\"}");
        try {
            ProviderException e = assertThrows(ProviderException.class, () ->
                    OpenAiCompatibleProvider.openAi(http).chat(new ProviderSettings("openai", "k", g.url(), "m", null, null, null), call));
            assertFalse(e.retryable());
        } finally {
            g.server().stop(0);
        }
        assertThrows(ProviderException.class, () -> OpenAiCompatibleProvider.openAi(http)
                .chat(new ProviderSettings("openai", null, "http://127.0.0.1:1", "m", null, null, null), call));
    }

    @Test
    void geminiChatSkipsThoughtsAndCountsThinkingTokens() throws Exception {
        String resp = "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"thinking...\",\"thought\":true},{\"text\":\"Answer\"}]},\"finishReason\":\"STOP\"}],"
                + "\"usageMetadata\":{\"promptTokenCount\":10,\"candidatesTokenCount\":4,\"thoughtsTokenCount\":6},\"modelVersion\":\"gemini-x\"}";
        Fake f = fake(200, "application/json", resp);
        try {
            GeminiProvider p = new GeminiProvider(http, "gemini-x", "gemini-embedding-001");
            ChatResult r = p.chat(new ProviderSettings("gemini", "AIza-test", f.url(), null, null, null, null), new ChatCall(null, "sys", call.messages(), 0, 64, true));
            assertEquals("Answer", r.text());
            assertEquals(10, r.inputTokens());
            assertEquals(10, r.outputTokens());
            assertEquals("AIza-test", f.lastHeaders().get().get("x-goog-api-key"));
            assertTrue(f.lastHeaders().get().get(":path").endsWith("/models/gemini-x:generateContent"));
            Map<String, Object> sent = Json.parseObject(f.lastBody().get());
            assertEquals("application/json", Json.obj(sent.get("generationConfig")).get("responseMimeType"));
        } finally {
            f.server().stop(0);
        }
    }

    @Test
    void geminiEmbeddingsAreNormalisedAndDimensionChecked() throws Exception {
        Fake f = fake(200, "application/json", "{\"embeddings\":[{\"values\":[3,4]},{\"values\":[0,2]}]}");
        try {
            GeminiProvider p = new GeminiProvider(http, "m", "gemini-embedding-001");
            ProviderSettings s = new ProviderSettings("gemini", "k", f.url(), null, null, null, null);
            List<float[]> v = p.embed(s, List.of("a", "b"), 2, false);
            assertEquals(0.6f, v.get(0)[0], 1e-6);
            assertEquals(1.0f, v.get(1)[1], 1e-6);
            assertThrows(ProviderException.class, () -> p.embed(s, List.of("a", "b"), 768, false));
        } finally {
            f.server().stop(0);
        }
    }

    @Test
    void anthropicStreamingParsesEvents() throws Exception {
        String sse = "event: message_start\ndata: {\"type\":\"message_start\",\"message\":{\"usage\":{\"input_tokens\":9}}}\n\n"
                + "event: content_block_delta\ndata: {\"type\":\"content_block_delta\",\"delta\":{\"type\":\"text_delta\",\"text\":\"Hi \"}}\n\n"
                + "event: content_block_delta\ndata: {\"type\":\"content_block_delta\",\"delta\":{\"type\":\"text_delta\",\"text\":\"there\"}}\n\n"
                + "event: message_delta\ndata: {\"type\":\"message_delta\",\"usage\":{\"output_tokens\":2}}\n\n";
        Fake f = fake(200, "text/event-stream", sse);
        try {
            List<String> deltas = new ArrayList<>();
            ChatResult r = new AnthropicProvider(http, "claude-x").stream(new ProviderSettings("anthropic", "sk-ant-x", f.url(), null, null, null, null), call, deltas::add);
            assertEquals("Hi there", r.text());
            assertEquals(9, r.inputTokens());
            assertEquals(2, r.outputTokens());
            assertEquals("2023-06-01", f.lastHeaders().get().get("anthropic-version"));
        } finally {
            f.server().stop(0);
        }
    }

    @Test
    void sigV4MatchesIndependentlyComputedSignature() {
        // Expected signature produced independently by botocore's SigV4Auth with the same inputs and timestamp.
        Map<String, String> h = AwsSigV4.sign("AKIDEXAMPLE", "wJalrXUtnFEMI/K7MDENG+bPxRfiCYEXAMPLEKEY", "us-east-1", "bedrock",
                URI.create("https://bedrock-runtime.us-east-1.amazonaws.com/model/anthropic.claude-v2%3A1/converse"), "{}",
                ZonedDateTime.of(2026, 1, 2, 3, 4, 5, 0, ZoneOffset.UTC));
        assertEquals("20260102T030405Z", h.get("X-Amz-Date"));
        assertEquals("AWS4-HMAC-SHA256 Credential=AKIDEXAMPLE/20260102/us-east-1/bedrock/aws4_request, SignedHeaders=content-type;host;x-amz-date, "
                + "Signature=a990bed480b2950382e833ac58b9849fdd6c7228e9646833ebd016dbab73a97c", h.get("Authorization"));
        assertEquals("/model/anthropic.claude-v2%253A1/converse", AwsSigV4.canonicalPath("/model/anthropic.claude-v2%3A1/converse"));
    }
}
