package com.codeatlas.github;

import com.codeatlas.audit.AuditService;
import com.codeatlas.common.ApiException;
import com.codeatlas.common.Maps;
import com.codeatlas.engine.guard.SecretRedactor;
import com.codeatlas.engine.json.Json;
import com.codeatlas.security.CryptoService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Tenant-scoped GitHub access. Read-only by default: write calls need {@code writeEnabled} on the connection,
 * a non-demo tenant, and a human approval recorded by the agent runtime before they reach this service.
 */
@Service
public class GitHubService {

    public static final String SAMPLE_REPO = "orbit-demo/nimbus-deploy";

    private final GitHubClient client;
    private final GithubConnectionRepository connections;
    private final SampleIssueRepository samples;
    private final CryptoService crypto;
    private final AuditService audit;

    public GitHubService(GitHubClient client, GithubConnectionRepository connections, SampleIssueRepository samples,
                         CryptoService crypto, AuditService audit) {
        this.client = client;
        this.connections = connections;
        this.samples = samples;
        this.crypto = crypto;
        this.audit = audit;
    }

    public Optional<String> token(UUID tenantId) {
        return connections.findByTenantId(tenantId).filter(c -> crypto.configured()).map(c -> crypto.decrypt(c.getTokenCipher()));
    }

    public boolean writeEnabled(UUID tenantId) {
        return connections.findByTenantId(tenantId).map(GithubConnection::isWriteEnabled).orElse(false);
    }

    public Map<String, Object> status(UUID tenantId) {
        return connections.findByTenantId(tenantId).map(c -> Maps.of("connected", true, "login", c.getLogin(), "tokenHint", c.getTokenHint(),
                "writeEnabled", c.isWriteEnabled(), "connectedAt", c.getCreatedAt()))
                .orElse(Maps.of("connected", false, "writeEnabled", false,
                        "note", "Public repositories can be read without a token (GitHub limits unauthenticated calls to 60 per hour)."));
    }

    public Map<String, Object> connect(UUID tenantId, UUID userId, String token, boolean writeEnabled) {
        if (!crypto.configured()) throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "Server encryption key is not configured");
        Map<String, Object> user = client.user(token.trim());
        GithubConnection c = connections.findByTenantId(tenantId).orElseGet(() -> GithubConnection.create().setTenantId(tenantId));
        connections.save(c.setTokenCipher(crypto.encrypt(token.trim())).setTokenHint(SecretRedactor.mask(token.trim()))
                .setLogin(Json.str(user, "login", null)).setWriteEnabled(writeEnabled).setCreatedBy(userId));
        audit.record("GITHUB_CONNECTED", Json.str(user, "login", "?"), "writeEnabled=" + writeEnabled);
        return status(tenantId);
    }

    public void disconnect(UUID tenantId) {
        connections.findByTenantId(tenantId).ifPresent(c -> {
            connections.delete(c);
            audit.record("GITHUB_DISCONNECTED", c.getLogin(), null);
        });
    }

    public record Issue(String repo, int number, String title, String body, String state, List<String> labels, String url, boolean sample) {
    }

    public List<Issue> issues(UUID tenantId, String repo, boolean demo) {
        if (demo || SAMPLE_REPO.equals(repo)) {
            return samples.findByTenantIdOrderByNumberAsc(tenantId).stream().map(GitHubService::fromSample).toList();
        }
        List<Issue> out = new ArrayList<>();
        for (Object o : client.issues(repo, token(tenantId).orElse(null), 30)) {
            Map<String, Object> m = Json.obj(o);
            if (m.containsKey("pull_request")) continue;
            out.add(fromApi(repo, m));
        }
        return out;
    }

    public Issue issue(UUID tenantId, String repo, int number, boolean demo) {
        if (demo || SAMPLE_REPO.equals(repo)) {
            return samples.findByTenantIdAndRepoAndNumber(tenantId, SAMPLE_REPO, number).map(GitHubService::fromSample)
                    .orElseThrow(() -> ApiException.notFound("Sample issue #" + number));
        }
        return fromApi(repo, client.issue(repo, number, token(tenantId).orElse(null)));
    }

    public List<Map<String, Object>> pullFiles(UUID tenantId, String repo, int number) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object o : client.pullFiles(repo, number, token(tenantId).orElse(null))) {
            Map<String, Object> f = Json.obj(o);
            out.add(Maps.of("filename", f.get("filename"), "status", f.get("status"), "additions", f.get("additions"),
                    "deletions", f.get("deletions"), "patch", f.get("patch") == null ? "" : truncate(f.get("patch").toString(), 6000)));
        }
        return out;
    }

    /** Executes an approved comment. Demo tenants never write to GitHub: the comment is recorded as simulated. */
    public Map<String, Object> postComment(UUID tenantId, boolean demo, String repo, int number, String body) {
        if (demo || SAMPLE_REPO.equals(repo)) {
            audit.record(tenantId, "agent", "GITHUB_COMMENT_SIMULATED", repo + "#" + number, truncate(body, 500), "SUCCESS");
            return Maps.of("simulated", true, "repo", repo, "issue", number, "note", "Demo tenant: comment recorded in the audit log, not posted to GitHub");
        }
        if (!writeEnabled(tenantId)) throw new ApiException(HttpStatus.FORBIDDEN, "GitHub write access is disabled for this organisation");
        Map<String, Object> r = client.commentOnIssue(repo, number, body, token(tenantId).orElse(null));
        audit.record(tenantId, "agent", "GITHUB_COMMENT_POSTED", repo + "#" + number, Json.str(r, "html_url", ""), "SUCCESS");
        return Maps.of("simulated", false, "url", r.get("html_url"));
    }

    static Issue fromSample(SampleIssue s) {
        List<String> labels = s.getLabels().isBlank() ? List.of() : List.of(s.getLabels().split(","));
        return new Issue(s.getRepo(), s.getNumber(), s.getTitle(), s.getBody(), s.getState(), labels, null, true);
    }

    static Issue fromApi(String repo, Map<String, Object> m) {
        List<String> labels = new ArrayList<>();
        for (Object l : Json.arr(m.get("labels"))) labels.add(Json.str(Json.obj(l), "name", ""));
        return new Issue(repo, (int) Json.num(m, "number", 0), Json.str(m, "title", ""), truncate(Json.str(m, "body", ""), 8000),
                Json.str(m, "state", "open"), labels, Json.str(m, "html_url", null), false);
    }

    static String truncate(String s, int n) {
        return s == null ? "" : (s.length() <= n ? s : s.substring(0, n) + "...");
    }
}
