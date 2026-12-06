package com.codeatlas.cli;

import com.codeatlas.engine.json.Json;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.LinkedHashMap;
import java.util.Map;

/** ~/.codeatlas/config.json (permissions 600). Environment variables CODEATLAS_API_URL / CODEATLAS_TOKEN take precedence. */
public record Config(String apiUrl, String token) {

    public static Path defaultPath() {
        String override = System.getenv("CODEATLAS_CONFIG");
        return override != null ? Path.of(override) : Path.of(System.getProperty("user.home"), ".codeatlas", "config.json");
    }

    public static Config load(Path path) throws IOException {
        String url = null;
        String token = null;
        if (Files.exists(path)) {
            Map<String, Object> m = Json.parseObject(Files.readString(path, StandardCharsets.UTF_8));
            url = Json.str(m, "apiUrl", null);
            token = Json.str(m, "token", null);
        }
        String envUrl = System.getenv("CODEATLAS_API_URL");
        String envToken = System.getenv("CODEATLAS_TOKEN");
        return new Config(envUrl != null && !envUrl.isBlank() ? envUrl : url, envToken != null && !envToken.isBlank() ? envToken : token);
    }

    public void save(Path path) throws IOException {
        Files.createDirectories(path.getParent());
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("apiUrl", apiUrl);
        m.put("token", token);
        Files.writeString(path, Json.pretty(m), StandardCharsets.UTF_8);
        try {
            Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("rw-------"));
        } catch (UnsupportedOperationException ignored) {
            // non-POSIX file system (Windows)
        }
    }
}
