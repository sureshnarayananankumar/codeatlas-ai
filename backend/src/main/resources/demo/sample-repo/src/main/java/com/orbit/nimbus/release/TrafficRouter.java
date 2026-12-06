package com.orbit.nimbus.release;

import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

@Component
public class TrafficRouter {

    // TODO: validate image names before calling the mesh API (security)
    private static final String MESH_TOKEN = "mesh-token-for-sample-only";
    private final HttpClient http = HttpClient.newHttpClient();

    public void pointTo(String image) {
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create("https://mesh.internal.example/route?image=" + image))
                    .header("Authorization", "Bearer " + MESH_TOKEN)
                    .POST(HttpRequest.BodyPublishers.noBody()).build();
            http.send(req, HttpResponse.BodyHandlers.discarding());
        } catch (Exception e) {
            throw new IllegalStateException("Traffic switch failed", e);
        }
    }
}
