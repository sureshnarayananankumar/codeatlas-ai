package com.codeatlas.mcp;

import com.codeatlas.audit.AuditService;
import com.codeatlas.common.ApiException;
import com.codeatlas.common.Jsons;
import com.codeatlas.common.Maps;
import com.codeatlas.engine.guard.SsrfGuard;
import com.codeatlas.engine.json.Json;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** MCP server registry: register Streamable HTTP servers (SSRF-checked) and discover their tools via tools/list. */
@Service
public class McpService {

    public static final List<Map<String, Object>> BUILTIN_TOOLS = List.of(
            Maps.of("name", "search_codebase", "description", "Hybrid search over indexed source code"),
            Maps.of("name", "search_documentation", "description", "Hybrid search over indexed documents with citations"),
            Maps.of("name", "analyse_github_issue", "description", "Classify an issue, find duplicates and related docs"),
            Maps.of("name", "review_pull_request", "description", "Rule-based plus model-assisted review of a pull request diff"),
            Maps.of("name", "generate_test_cases", "description", "Generate unit-test cases for an indexed source file"),
            Maps.of("name", "query_project_database", "description", "Read-only, parameterised queries over project metadata"));

    private final McpServerRepository repo;
    private final SsrfGuard ssrf;
    private final AuditService audit;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).followRedirects(HttpClient.Redirect.NEVER).build();

    public McpService(McpServerRepository repo, SsrfGuard ssrf, AuditService audit) {
        this.repo = repo;
        this.ssrf = ssrf;
        this.audit = audit;
    }

    public void ensureBuiltin(UUID tenantId, String endpoint) {
        if (repo.findByTenantIdAndName(tenantId, "codeatlas").isPresent()) return;
        repo.save(McpServer.create().setTenantId(tenantId).setName("codeatlas").setBuiltin(true).setTransport("streamable-http,stdio")
                .setEndpoint(endpoint).setCommand("java -jar codeatlas-mcp-server.jar --stdio")
                .setDescription("CodeAtlas MCP server: code and docs search, issue analysis, PR review, test generation, project queries")
                .setTools(Jsons.write(BUILTIN_TOOLS)).setStatus("AVAILABLE"));
    }

    public McpServer register(UUID tenantId, String name, String endpoint, String description) {
        if (!name.matches("[a-z0-9][a-z0-9_-]{1,40}")) throw ApiException.badRequest("Name must be lower-case letters, digits, - or _");
        URI uri = ssrf.validate(endpoint);
        if (repo.findByTenantIdAndName(tenantId, name).isPresent()) throw new ApiException(HttpStatus.CONFLICT, "Name already registered");
        McpServer s = repo.save(McpServer.create().setTenantId(tenantId).setName(name).setEndpoint(uri.toString())
                .setDescription(description).setTransport("streamable-http"));
        audit.record("MCP_SERVER_REGISTERED", name, uri.getHost());
        return probe(tenantId, s.getId());
    }

    public McpServer probe(UUID tenantId, UUID id) {
        McpServer s = repo.findByIdAndTenantId(id, tenantId).orElseThrow(() -> ApiException.notFound("MCP server"));
        if (s.isBuiltin()) return s;
        try {
            URI uri = ssrf.validate(s.getEndpoint());
            String sessionId = null;
            HttpResponse<String> init = post(uri, null, Maps.of("jsonrpc", "2.0", "id", 1, "method", "initialize", "params",
                    Maps.of("protocolVersion", "2025-06-18", "capabilities", Map.of(), "clientInfo", Map.of("name", "codeatlas-registry", "version", "1.0"))));
            sessionId = init.headers().firstValue("Mcp-Session-Id").orElse(null);
            post(uri, sessionId, Maps.of("jsonrpc", "2.0", "method", "notifications/initialized"));
            HttpResponse<String> list = post(uri, sessionId, Maps.of("jsonrpc", "2.0", "id", 2, "method", "tools/list", "params", Map.of()));
            Map<String, Object> rpc = parseRpc(list.body());
            Object tools = Json.obj(rpc.get("result")).get("tools");
            s.setTools(Jsons.write(Json.arr(tools).stream().map(t -> Maps.of("name", Json.obj(t).get("name"),
                    "description", Json.obj(t).get("description"))).toList())).setStatus("AVAILABLE");
        } catch (RuntimeException e) {
            s.setStatus("UNREACHABLE");
        }
        return repo.save(s.setLastCheckedAt(Instant.now()));
    }

    private HttpResponse<String> post(URI uri, String session, Map<String, Object> body) {
        try {
            HttpRequest.Builder b = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(10)).header("Content-Type", "application/json")
                    .header("Accept", "application/json, text/event-stream").POST(HttpRequest.BodyPublishers.ofString(Json.write(body)));
            if (session != null) b.header("Mcp-Session-Id", session);
            HttpResponse<String> r = http.send(b.build(), HttpResponse.BodyHandlers.ofString());
            if (r.statusCode() / 100 != 2) throw new IllegalStateException("HTTP " + r.statusCode());
            return r;
        } catch (Exception e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            throw new IllegalStateException("MCP call failed", e);
        }
    }

    /** Streamable HTTP servers may answer with JSON or with an SSE stream carrying the JSON-RPC message. */
    static Map<String, Object> parseRpc(String body) {
        String t = body.strip();
        if (t.startsWith("{")) return Json.parseObject(t);
        for (String line : t.split("\n")) {
            if (line.startsWith("data:")) {
                String d = line.substring(5).trim();
                if (d.startsWith("{") && d.contains("\"result\"")) return Json.parseObject(d);
            }
        }
        throw new IllegalStateException("No JSON-RPC result");
    }

    public void delete(UUID tenantId, UUID id) {
        McpServer s = repo.findByIdAndTenantId(id, tenantId).orElseThrow(() -> ApiException.notFound("MCP server"));
        if (s.isBuiltin()) throw ApiException.badRequest("The built-in server cannot be removed");
        repo.delete(s);
        audit.record("MCP_SERVER_REMOVED", s.getName(), null);
    }
}
