package com.codeatlas.cli;

import com.codeatlas.engine.json.Json;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;

/** Small JSON/multipart REST client for the CodeAtlas API. */
public class ApiClient {

    public static final class ApiError extends IOException {
        private static final long serialVersionUID = 1L;
        public final int status;

        ApiError(int status, String message) {
            super(message);
            this.status = status;
        }
    }

    private final Config config;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    public ApiClient(Config config) {
        if (config.apiUrl() == null || config.apiUrl().isBlank()) throw new IllegalStateException("API URL not configured. Run: codeatlas init");
        this.config = config;
    }

    private HttpRequest.Builder req(String path) {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(config.apiUrl().replaceAll("/$", "") + path)).timeout(Duration.ofMinutes(5));
        if (config.token() != null && !config.token().isBlank()) b.header("Authorization", "Bearer " + config.token());
        return b;
    }

    public Object get(String path) throws IOException, InterruptedException {
        return send(req(path).GET().build());
    }

    public Object post(String path, Object body) throws IOException, InterruptedException {
        return send(req(path).header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(Json.write(body))).build());
    }

    public Object post(String path, Object body, String idempotencyKey) throws IOException, InterruptedException {
        return send(req(path).header("Content-Type", "application/json").header("Idempotency-Key", idempotencyKey)
                .POST(HttpRequest.BodyPublishers.ofString(Json.write(body))).build());
    }

    public Object upload(String path, String filename, byte[] content) throws IOException, InterruptedException {
        String boundary = "----codeatlas" + UUID.randomUUID();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"" + filename.replace("\"", "")
                + "\"\r\nContent-Type: application/zip\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(content);
        out.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        return send(req(path).header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(out.toByteArray())).build());
    }

    private Object send(HttpRequest r) throws IOException, InterruptedException {
        HttpResponse<String> resp = http.send(r, HttpResponse.BodyHandlers.ofString());
        if (resp.statusCode() / 100 != 2) {
            String msg = resp.body();
            try {
                Object d = Json.parseObject(resp.body()).get("detail");
                if (d != null) msg = d.toString();
            } catch (RuntimeException ignored) {
                // not JSON
            }
            throw new ApiError(resp.statusCode(), "HTTP " + resp.statusCode() + ": " + msg);
        }
        return resp.body().isBlank() ? null : Json.parse(resp.body());
    }
}
