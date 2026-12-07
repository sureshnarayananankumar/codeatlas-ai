package com.codeatlas.config;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Accepts the {@code postgresql://user:password@host/db?sslmode=require} connection strings that hosted Postgres
 * providers (Neon, Render, Supabase, Heroku) display, and turns them into the JDBC URL and credentials Spring needs.
 * JDBC URLs ({@code jdbc:postgresql://...}) are left alone.
 */
public final class DatabaseUrl {

    public record Jdbc(String url, String username, String password) {
    }

    private DatabaseUrl() {
    }

    /** Returns null when the value is blank or already a JDBC URL. */
    public static Jdbc fromProviderUrl(String value) {
        if (value == null || value.isBlank()) return null;
        String v = value.trim();
        if (!(v.startsWith("postgres://") || v.startsWith("postgresql://"))) return null;
        URI u = URI.create(v.replaceFirst("^postgres(ql)?://", "http://"));
        if (u.getHost() == null) throw new IllegalArgumentException("DATABASE_URL has no host");
        String user = null;
        String pass = null;
        String info = u.getRawUserInfo();
        if (info != null) {
            int i = info.indexOf(':');
            user = decode(i < 0 ? info : info.substring(0, i));
            pass = i < 0 ? null : decode(info.substring(i + 1));
        }
        String db = u.getPath() == null || u.getPath().length() <= 1 ? "postgres" : u.getPath().substring(1);
        List<String> params = new ArrayList<>();
        if (u.getRawQuery() != null) {
            for (String p : u.getRawQuery().split("&")) {
                // libpq-only option; pgjdbc negotiates channel binding itself
                if (!p.isBlank() && !p.startsWith("channel_binding=")) params.add(p);
            }
        }
        StringBuilder url = new StringBuilder("jdbc:postgresql://").append(u.getHost());
        if (u.getPort() > 0) url.append(':').append(u.getPort());
        url.append('/').append(db);
        if (!params.isEmpty()) url.append('?').append(String.join("&", params));
        return new Jdbc(url.toString(), user, pass);
    }

    /** Spring properties to set before start-up, or an empty map. */
    public static Map<String, String> springProperties(String value) {
        Jdbc j = fromProviderUrl(value);
        if (j == null) return Map.of();
        java.util.LinkedHashMap<String, String> m = new java.util.LinkedHashMap<>();
        m.put("spring.datasource.url", j.url());
        if (j.username() != null) m.put("spring.datasource.username", j.username());
        if (j.password() != null) m.put("spring.datasource.password", j.password());
        return m;
    }

    private static String decode(String s) {
        return URLDecoder.decode(s.replace("+", "%2B"), StandardCharsets.UTF_8);
    }
}
