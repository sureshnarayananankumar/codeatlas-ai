package com.codeatlas.github;

import com.codeatlas.common.ApiException;
import com.codeatlas.engine.json.Json;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Minimal GitHub REST client. Hosts are fixed (api.github.com, codeload.github.com) so user input can never redirect
 * requests elsewhere. Read calls work without a token for public repositories; write calls require a token with
 * write scope and are only invoked after human approval.
 */
@Component
public class GitHubClient {

    public static final Pattern REPO = Pattern.compile("^[A-Za-z0-9_.-]{1,100}/[A-Za-z0-9_.-]{1,100}$");
    private static final String API = "https://api.github.com";
    private static final long MAX_ARCHIVE_BYTES = 25L * 1024 * 1024;
    private static final long MAX_TOTAL_UNCOMPRESSED = 40L * 1024 * 1024;
    private static final long MAX_FILE_BYTES = 200L * 1024;

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL).build();

    public static String requireRepo(String fullName) {
        if (fullName == null || !REPO.matcher(fullName.trim()).matches()) throw ApiException.badRequest("Repository must look like owner/name");
        return fullName.trim();
    }

    private HttpRequest.Builder req(String url, String token) {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(30))
                .header("Accept", "application/vnd.github+json").header("X-GitHub-Api-Version", "2022-11-28")
                .header("User-Agent", "codeatlas-ai");
        if (token != null && !token.isBlank()) b.header("Authorization", "Bearer " + token);
        return b;
    }

    private Object getJson(String path, String token) {
        try {
            HttpResponse<String> r = http.send(req(API + path, token).GET().build(), HttpResponse.BodyHandlers.ofString());
            check(r.statusCode(), r.body());
            return Json.parse(r.body());
        } catch (IOException e) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "GitHub is unreachable");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "Interrupted");
        }
    }

    private Object postJson(String path, String token, Object body) {
        try {
            HttpResponse<String> r = http.send(req(API + path, token).header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(Json.write(body))).build(), HttpResponse.BodyHandlers.ofString());
            check(r.statusCode(), r.body());
            return Json.parse(r.body());
        } catch (IOException e) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "GitHub is unreachable");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "Interrupted");
        }
    }

    private static void check(int status, String body) {
        if (status / 100 == 2) return;
        if (status == 404) throw new ApiException(HttpStatus.NOT_FOUND, "GitHub resource not found (private repositories need a connected token)");
        if (status == 401) throw new ApiException(HttpStatus.UNAUTHORIZED, "GitHub token is invalid");
        if (status == 403 || status == 429) throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "GitHub rate limit or permission error");
        throw new ApiException(HttpStatus.BAD_GATEWAY, "GitHub returned HTTP " + status);
    }

    public Map<String, Object> user(String token) {
        return Json.obj(getJson("/user", token));
    }

    public Map<String, Object> repo(String fullName, String token) {
        return Json.obj(getJson("/repos/" + requireRepo(fullName), token));
    }

    public List<Object> issues(String fullName, String token, int perPage) {
        return Json.arr(getJson("/repos/" + requireRepo(fullName) + "/issues?state=open&per_page=" + Math.min(50, perPage), token));
    }

    public Map<String, Object> issue(String fullName, int number, String token) {
        return Json.obj(getJson("/repos/" + requireRepo(fullName) + "/issues/" + number, token));
    }

    public List<Object> pullFiles(String fullName, int number, String token) {
        return Json.arr(getJson("/repos/" + requireRepo(fullName) + "/pulls/" + number + "/files?per_page=50", token));
    }

    public Map<String, Object> commentOnIssue(String fullName, int number, String body, String token) {
        if (token == null || token.isBlank()) throw new ApiException(HttpStatus.FORBIDDEN, "No GitHub token with write access is connected");
        return Json.obj(postJson("/repos/" + requireRepo(fullName) + "/issues/" + number + "/comments", token, Map.of("body", body)));
    }

    public Object addLabels(String fullName, int number, List<String> labels, String token) {
        if (token == null || token.isBlank()) throw new ApiException(HttpStatus.FORBIDDEN, "No GitHub token with write access is connected");
        return postJson("/repos/" + requireRepo(fullName) + "/issues/" + number + "/labels", token, Map.of("labels", labels));
    }

    /** Downloads the repository zipball and returns text files, with zip-bomb and size limits. */
    public Map<String, String> sourceFiles(String fullName, String ref, String token, int maxFiles) {
        String path = "/repos/" + requireRepo(fullName) + "/zipball" + (ref == null || ref.isBlank() ? "" : "/" + ref.replaceAll("[^A-Za-z0-9_./-]", ""));
        try {
            HttpResponse<InputStream> r = http.send(req(API + path, token).GET().build(), HttpResponse.BodyHandlers.ofInputStream());
            byte[] zip;
            try (InputStream in = r.body()) {
                zip = in.readNBytes((int) MAX_ARCHIVE_BYTES + 1);
            }
            check(r.statusCode(), "");
            if (zip.length > MAX_ARCHIVE_BYTES) throw ApiException.badRequest("Repository archive is larger than 25 MB");
            return unzip(zip, maxFiles);
        } catch (IOException e) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "Could not download repository archive");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "Interrupted");
        }
    }

    public static Map<String, String> unzip(byte[] zip, int maxFiles) throws IOException {
        Map<String, String> files = new LinkedHashMap<>();
        long total = 0;
        try (ZipInputStream zin = new ZipInputStream(new ByteArrayInputStream(zip))) {
            ZipEntry e;
            while ((e = zin.getNextEntry()) != null && files.size() < maxFiles) {
                if (e.isDirectory()) continue;
                String name = e.getName();
                if (name.contains("..")) continue;
                int slash = name.indexOf('/');
                String rel = slash > 0 && name.substring(0, slash).contains("-") ? name.substring(slash + 1) : name;
                if (!isIndexable(rel)) continue;
                byte[] buf = zin.readNBytes((int) MAX_FILE_BYTES + 1);
                if (buf.length > MAX_FILE_BYTES) continue;
                total += buf.length;
                if (total > MAX_TOTAL_UNCOMPRESSED) break;
                String text = new String(buf, StandardCharsets.UTF_8);
                if (text.indexOf('\u0000') >= 0) continue;
                files.put(rel, text);
            }
        }
        return files;
    }

    static boolean isIndexable(String path) {
        String p = path.toLowerCase();
        if (p.contains("node_modules/") || p.contains("/dist/") || p.contains("/build/") || p.contains("/target/") || p.startsWith(".git/")
                || p.contains("/vendor/") || p.endsWith(".min.js") || p.endsWith("package-lock.json")) return false;
        return p.matches(".*\\.(java|kt|ts|tsx|js|jsx|py|go|rb|rs|cs|php|sql|md|yml|yaml|xml|gradle|properties|html|scss|css|json)$")
                || p.endsWith("dockerfile");
    }
}
