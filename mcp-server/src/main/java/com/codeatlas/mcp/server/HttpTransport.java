package com.codeatlas.mcp.server;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;

/**
 * MCP Streamable HTTP transport (single endpoint {@code /mcp}). POST carries JSON-RPC; responses are returned as
 * {@code application/json}. Sessions are issued on initialize via {@code Mcp-Session-Id}. The Origin header is
 * validated to prevent DNS-rebinding, and the server binds to localhost unless told otherwise.
 */
public class HttpTransport {

    private final McpProtocol protocol;
    private final Set<String> allowedOrigins;
    private final Set<String> sessions = ConcurrentHashMap.newKeySet();
    private HttpServer server;

    public HttpTransport(McpProtocol protocol, Set<String> allowedOrigins) {
        this.protocol = protocol;
        this.allowedOrigins = allowedOrigins;
    }

    public int start(String host, int port) throws IOException {
        server = HttpServer.create(new InetSocketAddress(host, port), 0);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/mcp", this::handle);
        server.createContext("/health", ex -> send(ex, 200, "application/json", "{\"status\":\"UP\"}", null));
        server.start();
        return server.getAddress().getPort();
    }

    public void stop() {
        if (server != null) server.stop(0);
    }

    void handle(HttpExchange ex) throws IOException {
        String origin = ex.getRequestHeaders().getFirst("Origin");
        if (origin != null && !allowedOrigins.contains(origin)) {
            send(ex, 403, "application/json", "{\"error\":\"Origin not allowed\"}", null);
            return;
        }
        String session = ex.getRequestHeaders().getFirst("Mcp-Session-Id");
        switch (ex.getRequestMethod()) {
            case "POST" -> {
                String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                boolean isInit = body.contains("\"initialize\"");
                if (!isInit && session != null && !sessions.contains(session)) {
                    send(ex, 404, "application/json", "{\"error\":\"Unknown session\"}", null);
                    return;
                }
                String resp = protocol.handle(body);
                if (resp == null) {
                    send(ex, 202, null, "", null);
                    return;
                }
                String newSession = null;
                if (isInit && resp.contains("\"result\"")) {
                    newSession = UUID.randomUUID().toString();
                    sessions.add(newSession);
                }
                send(ex, 200, "application/json", resp, newSession);
            }
            case "DELETE" -> {
                if (session != null) sessions.remove(session);
                send(ex, 204, null, "", null);
            }
            case "GET" -> send(ex, 405, "application/json", "{\"error\":\"Server-initiated streams are not offered\"}", null);
            default -> send(ex, 405, null, "", null);
        }
    }

    static void send(HttpExchange ex, int status, String type, String body, String session) throws IOException {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        if (type != null) ex.getResponseHeaders().add("Content-Type", type);
        if (session != null) ex.getResponseHeaders().add("Mcp-Session-Id", session);
        ex.sendResponseHeaders(status, b.length == 0 ? -1 : b.length);
        if (b.length > 0) {
            try (OutputStream os = ex.getResponseBody()) {
                os.write(b);
            }
        }
        ex.close();
    }
}
