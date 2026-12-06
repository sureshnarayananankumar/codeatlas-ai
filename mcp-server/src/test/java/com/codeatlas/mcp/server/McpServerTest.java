package com.codeatlas.mcp.server;

import com.codeatlas.engine.json.Json;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class McpServerTest {

    final McpProtocol protocol = new McpProtocol((tool, args) -> {
        if (tool.equals("search_codebase")) return Map.of("hits", List.of(Map.of("title", "Foo.java")), "query", args.get("query"));
        throw new IllegalStateException("backend down");
    });

    @Test
    void initializeNegotiatesVersionAndAdvertisesTools() {
        Map<String, Object> r = Json.parseObject(protocol.handle("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{\"protocolVersion\":\"2025-03-26\"}}"));
        Map<String, Object> result = Json.obj(r.get("result"));
        assertEquals("2025-03-26", result.get("protocolVersion"));
        assertTrue(Json.obj(result.get("capabilities")).containsKey("tools"));
        Map<String, Object> l = Json.parseObject(protocol.handle("{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/list\"}"));
        List<Object> tools = Json.arr(Json.obj(l.get("result")).get("tools"));
        assertEquals(6, tools.size());
        assertTrue(tools.stream().anyMatch(t -> Json.obj(t).get("name").equals("query_project_database")));
    }

    @Test
    void notificationsGetNoResponseAndUnknownMethodsError() {
        assertNull(protocol.handle("{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}"));
        Map<String, Object> e = Json.parseObject(protocol.handle("{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"resources/list\"}"));
        assertEquals(-32601L, Json.obj(e.get("error")).get("code"));
        Map<String, Object> p = Json.parseObject(protocol.handle("{not json"));
        assertEquals(-32700L, Json.obj(p.get("error")).get("code"));
    }

    @Test
    void toolCallReturnsContentAndReportsToolErrorsInBand() {
        Map<String, Object> ok = Json.obj(Json.parseObject(protocol.handle(
                "{\"jsonrpc\":\"2.0\",\"id\":4,\"method\":\"tools/call\",\"params\":{\"name\":\"search_codebase\",\"arguments\":{\"query\":\"retry\"}}}")).get("result"));
        assertEquals(false, ok.get("isError"));
        assertTrue(Json.obj(Json.arr(ok.get("content")).get(0)).get("text").toString().contains("Foo.java"));
        Map<String, Object> bad = Json.obj(Json.parseObject(protocol.handle(
                "{\"jsonrpc\":\"2.0\",\"id\":5,\"method\":\"tools/call\",\"params\":{\"name\":\"search_documentation\",\"arguments\":{}}}")).get("result"));
        assertEquals(true, bad.get("isError"));
        Map<String, Object> unknown = Json.parseObject(protocol.handle(
                "{\"jsonrpc\":\"2.0\",\"id\":6,\"method\":\"tools/call\",\"params\":{\"name\":\"rm_rf\"}}"));
        assertEquals(-32602L, Json.obj(unknown.get("error")).get("code"));
    }

    @Test
    void stdioTransportIsLineDelimited() throws Exception {
        String in = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"ping\"}\n{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}\n"
                + "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/list\"}\n";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        new StdioTransport(protocol).run(new ByteArrayInputStream(in.getBytes(StandardCharsets.UTF_8)), out);
        String[] lines = out.toString(StandardCharsets.UTF_8).strip().split("\n");
        assertEquals(2, lines.length);
        assertEquals(1L, Json.parseObject(lines[0]).get("id"));
        assertEquals(2L, Json.parseObject(lines[1]).get("id"));
    }

    @Test
    void streamableHttpIssuesSessionsAndChecksOrigin() throws Exception {
        HttpTransport t = new HttpTransport(protocol, Set.of("http://localhost"));
        int port = t.start("127.0.0.1", 0);
        try {
            HttpClient c = HttpClient.newHttpClient();
            URI uri = URI.create("http://127.0.0.1:" + port + "/mcp");
            HttpResponse<String> init = c.send(HttpRequest.newBuilder(uri).header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{}}")).build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(200, init.statusCode());
            String session = init.headers().firstValue("Mcp-Session-Id").orElseThrow();
            HttpResponse<String> note = c.send(HttpRequest.newBuilder(uri).header("Mcp-Session-Id", session)
                    .POST(HttpRequest.BodyPublishers.ofString("{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}")).build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(202, note.statusCode());
            HttpResponse<String> list = c.send(HttpRequest.newBuilder(uri).header("Mcp-Session-Id", session)
                    .POST(HttpRequest.BodyPublishers.ofString("{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/list\"}")).build(),
                    HttpResponse.BodyHandlers.ofString());
            assertTrue(list.body().contains("search_codebase"));
            HttpResponse<String> stale = c.send(HttpRequest.newBuilder(uri).header("Mcp-Session-Id", "nope")
                    .POST(HttpRequest.BodyPublishers.ofString("{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"ping\"}")).build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(404, stale.statusCode());
            HttpResponse<String> evil = c.send(HttpRequest.newBuilder(uri).header("Origin", "https://evil.example")
                    .POST(HttpRequest.BodyPublishers.ofString("{\"jsonrpc\":\"2.0\",\"id\":4,\"method\":\"ping\"}")).build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(403, evil.statusCode());
        } finally {
            t.stop();
        }
    }

    @Test
    void backendClientSendsTokenAndSurfacesErrors() throws Exception {
        AtomicReference<String> auth = new AtomicReference<>();
        HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        s.createContext("/api/mcp/tools/", ex -> {
            auth.set(ex.getRequestHeaders().getFirst("Authorization"));
            boolean fail = ex.getRequestURI().getPath().endsWith("generate_test_cases");
            byte[] b = (fail ? "{\"detail\":\"fileId is required\"}" : "{\"rows\":[]}").getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(fail ? 400 : 200, b.length);
            try (OutputStream os = ex.getResponseBody()) {
                os.write(b);
            }
        });
        s.start();
        try {
            BackendClient client = new BackendClient("http://127.0.0.1:" + s.getAddress().getPort() + "/", "ca_test");
            assertEquals(Map.of("rows", List.of()), client.callTool("query_project_database", Map.of("query", "documents")));
            assertEquals("Bearer ca_test", auth.get());
            Exception e = null;
            try {
                client.callTool("generate_test_cases", Map.of());
            } catch (Exception ex) {
                e = ex;
            }
            assertTrue(e != null && e.getMessage().contains("fileId is required"));
        } finally {
            s.stop(0);
        }
    }
}
