package com.codeatlas.rag;

import com.codeatlas.config.AppProperties;
import com.codeatlas.engine.json.Json;
import com.codeatlas.engine.rag.Chunk;
import com.codeatlas.engine.rag.ScoredChunk;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Optional OpenSearch BM25 backend (enabled when OPENSEARCH_URL is set) for corpora too large for the in-memory
 * index. Index: {@code codeatlas-chunks}; documents carry tenant and kind fields and every query filters on tenant.
 */
@Component
public class OpenSearchKeywordIndex {

    private static final Logger log = LoggerFactory.getLogger(OpenSearchKeywordIndex.class);
    private static final String INDEX = "codeatlas-chunks";
    private final String baseUrl;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    public OpenSearchKeywordIndex(AppProperties props) {
        String u = props.integrations().opensearchUrl();
        this.baseUrl = u == null || u.isBlank() ? null : u.replaceAll("/$", "");
    }

    public boolean enabled() {
        return baseUrl != null;
    }

    public void index(UUID tenantId, String kind, Chunk c) {
        if (!enabled()) return;
        Map<String, Object> doc = Map.of("tenant", tenantId.toString(), "kind", kind, "documentId", c.docId(), "title", c.title(),
                "content", c.text(), "position", c.position(), "section", c.metadata().getOrDefault("section", ""));
        send("PUT", "/" + INDEX + "/_doc/" + java.net.URLEncoder.encode(c.id(), java.nio.charset.StandardCharsets.UTF_8), Json.write(doc));
    }

    public List<ScoredChunk> search(UUID tenantId, String kind, String query, int k) {
        Map<String, Object> q = Map.of("size", k, "query", Map.of("bool", Map.of(
                "must", List.of(Map.of("multi_match", Map.of("query", query, "fields", List.of("title^2", "content")))),
                "filter", List.of(Map.of("term", Map.of("tenant", tenantId.toString())), Map.of("term", Map.of("kind", kind))))));
        String resp = send("POST", "/" + INDEX + "/_search", Json.write(q));
        List<ScoredChunk> out = new ArrayList<>();
        if (resp == null) return out;
        Map<String, Object> hitsObj = Json.obj(Json.parseObject(resp).get("hits"));
        int rank = 1;
        for (Object h : Json.arr(hitsObj.get("hits"))) {
            Map<String, Object> hit = Json.obj(h);
            Map<String, Object> src = Json.obj(hit.get("_source"));
            Chunk c = new Chunk(Json.str(hit, "_id", ""), Json.str(src, "documentId", ""), Json.str(src, "title", ""), Json.str(src, "content", ""),
                    (int) Json.num(src, "position", 0), Map.of("section", Json.str(src, "section", ""), "kind", kind));
            out.add(new ScoredChunk(c, Json.num(hit, "_score", 0), rank++));
        }
        return out;
    }

    private String send(String method, String path, String body) {
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + path)).timeout(Duration.ofSeconds(10))
                    .header("Content-Type", "application/json").method(method, HttpRequest.BodyPublishers.ofString(body)).build();
            HttpResponse<String> r = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (r.statusCode() / 100 != 2) {
                log.warn("OpenSearch {} {} -> {}", method, path, r.statusCode());
                return null;
            }
            return r.body();
        } catch (Exception e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            log.warn("OpenSearch unavailable: {}", e.getClass().getSimpleName());
            return null;
        }
    }
}
