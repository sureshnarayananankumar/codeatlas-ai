package com.codeatlas.gateway.provider;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.function.Consumer;

/** Thin wrapper over java.net.http with consistent error mapping and SSE line parsing. */
public final class Http {

    private final HttpClient client;
    private final Duration timeout;

    public Http(Duration timeout) {
        this.timeout = timeout;
        this.client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NEVER).build();
    }

    public String postJson(String provider, String url, Map<String, String> headers, String body) {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url)).timeout(timeout)
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body));
        headers.forEach(b::header);
        return send(provider, b.build());
    }

    public String get(String provider, String url, Map<String, String> headers) {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(15)).GET();
        headers.forEach(b::header);
        return send(provider, b.build());
    }

    private String send(String provider, HttpRequest req) {
        try {
            HttpResponse<String> r = client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (r.statusCode() / 100 != 2) throw ProviderException.fromStatus(provider, r.statusCode(), r.body());
            return r.body();
        } catch (IOException e) {
            throw new ProviderException(provider + " network error: " + e.getClass().getSimpleName(), 0, true);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ProviderException(provider + " call interrupted", 0, false);
        }
    }

    /** POSTs and feeds each SSE {@code data:} payload to {@code onData}. */
    public void postSse(String provider, String url, Map<String, String> headers, String body, Consumer<String> onData) {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url)).timeout(timeout)
                .header("Content-Type", "application/json").header("Accept", "text/event-stream")
                .POST(HttpRequest.BodyPublishers.ofString(body));
        headers.forEach(b::header);
        try {
            HttpResponse<InputStream> r = client.send(b.build(), HttpResponse.BodyHandlers.ofInputStream());
            if (r.statusCode() / 100 != 2) {
                String err;
                try (InputStream in = r.body()) {
                    err = new String(in.readNBytes(2000), StandardCharsets.UTF_8);
                }
                throw ProviderException.fromStatus(provider, r.statusCode(), err);
            }
            try (BufferedReader br = new BufferedReader(new InputStreamReader(r.body(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) {
                    if (line.startsWith("data:")) {
                        String data = line.substring(5).trim();
                        if (data.equals("[DONE]")) break;
                        if (!data.isEmpty()) onData.accept(data);
                    }
                }
            }
        } catch (IOException e) {
            throw new ProviderException(provider + " stream error: " + e.getClass().getSimpleName(), 0, true);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ProviderException(provider + " stream interrupted", 0, false);
        }
    }
}
