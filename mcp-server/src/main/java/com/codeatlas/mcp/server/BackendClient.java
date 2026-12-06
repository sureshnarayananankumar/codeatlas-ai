package com.codeatlas.mcp.server;

import com.codeatlas.engine.json.Json;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;

/** Calls the CodeAtlas REST API with a personal API token. Tenant isolation, quotas and audit happen server-side. */
public class BackendClient {

    private final String baseUrl;
    private final String token;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    public BackendClient(String baseUrl, String token) {
        this.baseUrl = baseUrl.replaceAll("/$", "");
        this.token = token;
    }

    public Object callTool(String tool, Map<String, Object> args) throws IOException, InterruptedException {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(baseUrl + "/api/mcp/tools/" + tool))
                .timeout(Duration.ofSeconds(120)).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(Json.write(args)));
        if (token != null && !token.isBlank()) b.header("Authorization", "Bearer " + token);
        HttpResponse<String> r = http.send(b.build(), HttpResponse.BodyHandlers.ofString());
        if (r.statusCode() / 100 != 2) {
            String detail = r.body();
            try {
                Object d = Json.parseObject(r.body()).get("detail");
                if (d != null) detail = d.toString();
            } catch (RuntimeException ignored) {
                // non-JSON error body
            }
            throw new IOException("CodeAtlas API returned HTTP " + r.statusCode() + ": " + detail);
        }
        return Json.parse(r.body());
    }
}
