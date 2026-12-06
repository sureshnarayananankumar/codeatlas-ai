package com.codeatlas.mcp.server;

import com.codeatlas.engine.json.Json;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Transport-independent MCP JSON-RPC 2.0 handler: initialize, ping, tools/list, tools/call.
 * Returns {@code null} for notifications (no response must be sent).
 */
public class McpProtocol {

    public static final String PROTOCOL_VERSION = "2025-06-18";
    static final List<String> SUPPORTED_VERSIONS = List.of("2025-06-18", "2025-03-26", "2024-11-05");

    public interface ToolInvoker {
        Object invoke(String tool, Map<String, Object> args) throws Exception;
    }

    private final ToolInvoker invoker;

    public McpProtocol(ToolInvoker invoker) {
        this.invoker = invoker;
    }

    public String handle(String raw) {
        Object id = null;
        try {
            Object parsed = Json.parse(raw);
            if (!(parsed instanceof Map<?, ?>)) return error(null, -32600, "Batch requests are not supported");
            Map<String, Object> msg = Json.obj(parsed);
            id = msg.get("id");
            String method = Json.str(msg, "method", null);
            if (method == null) return id == null ? null : error(id, -32600, "Invalid request");
            boolean notification = !msg.containsKey("id");
            Map<String, Object> params = msg.get("params") instanceof Map<?, ?> ? Json.obj(msg.get("params")) : Map.of();
            Object result = switch (method) {
                case "initialize" -> initialize(params);
                case "ping" -> Map.of();
                case "tools/list" -> Map.of("tools", ToolCatalog.TOOLS);
                case "tools/call" -> callTool(params);
                case "notifications/initialized", "notifications/cancelled" -> null;
                default -> {
                    if (notification) yield null;
                    throw new RpcError(-32601, "Method not found: " + method);
                }
            };
            if (notification) return null;
            Map<String, Object> resp = new LinkedHashMap<>();
            resp.put("jsonrpc", "2.0");
            resp.put("id", id);
            resp.put("result", result == null ? Map.of() : result);
            return Json.write(resp);
        } catch (RpcError e) {
            return error(id, e.code, e.getMessage());
        } catch (IllegalArgumentException e) {
            return error(id, -32700, "Parse error");
        }
    }

    Map<String, Object> initialize(Map<String, Object> params) {
        String requested = Json.str(params, "protocolVersion", PROTOCOL_VERSION);
        String version = SUPPORTED_VERSIONS.contains(requested) ? requested : PROTOCOL_VERSION;
        return Map.of("protocolVersion", version,
                "capabilities", Map.of("tools", Map.of("listChanged", false)),
                "serverInfo", Map.of("name", "codeatlas-mcp-server", "title", "CodeAtlas AI", "version", "1.0.0"),
                "instructions", "Tools search and analyse code and documentation indexed in CodeAtlas. All tools are read-only.");
    }

    Map<String, Object> callTool(Map<String, Object> params) {
        String name = Json.str(params, "name", "");
        if (ToolCatalog.TOOLS.stream().noneMatch(t -> t.get("name").equals(name))) throw new RpcError(-32602, "Unknown tool: " + name);
        Map<String, Object> args = params.get("arguments") instanceof Map<?, ?> ? Json.obj(params.get("arguments")) : Map.of();
        try {
            Object out = invoker.invoke(name, args);
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("content", List.of(Map.of("type", "text", "text", Json.pretty(out))));
            r.put("structuredContent", out instanceof Map<?, ?> ? out : Map.of("result", out));
            r.put("isError", false);
            return r;
        } catch (Exception e) {
            // Tool failures are reported in-band so the model can react, per the MCP specification.
            return Map.of("content", List.of(Map.of("type", "text", "text", "Error: " + e.getMessage())), "isError", true);
        }
    }

    static String error(Object id, int code, String message) {
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("jsonrpc", "2.0");
        resp.put("id", id);
        resp.put("error", Map.of("code", code, "message", message));
        return Json.write(resp);
    }

    static final class RpcError extends RuntimeException {
        private static final long serialVersionUID = 1L;
        final int code;

        RpcError(int code, String message) {
            super(message);
            this.code = code;
        }
    }
}
