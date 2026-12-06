package com.codeatlas.gateway;

import com.codeatlas.audit.AuditService;
import com.codeatlas.common.ApiException;
import com.codeatlas.common.Maps;
import com.codeatlas.config.AppProperties;
import com.codeatlas.engine.guard.SecretRedactor;
import com.codeatlas.engine.guard.SsrfGuard;
import com.codeatlas.gateway.provider.GatewayRouter;
import com.codeatlas.gateway.provider.LlmProvider;
import com.codeatlas.gateway.provider.ProviderSettings;
import com.codeatlas.security.CryptoService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Resolves which providers a tenant can use. Tenant-specific settings (encrypted in the database) take precedence
 * over platform defaults supplied through environment variables. Keys never leave this service in plaintext.
 */
@Service
public class ProviderService {

    public static final Map<String, Integer> DEFAULT_PRIORITY = Map.of(
            "gemini", 10, "openai", 20, "anthropic", 30, "openrouter", 40, "bedrock", 50, "ollama", 60);
    private static final Set<String> STREAMING = Set.of("gemini", "openai", "anthropic", "openrouter", "ollama");

    private final ProviderCatalog catalog;
    private final ProviderConfigRepository repo;
    private final CryptoService crypto;
    private final AppProperties props;
    private final SsrfGuard ssrf;
    private final AuditService audit;
    /** Health of platform-level (env) providers, which have no database row. */
    private final Map<String, Map<String, Object>> platformHealth = new ConcurrentHashMap<>();

    public ProviderService(ProviderCatalog catalog, ProviderConfigRepository repo, CryptoService crypto, AppProperties props,
                           SsrfGuard ssrf, AuditService audit) {
        this.catalog = catalog;
        this.repo = repo;
        this.crypto = crypto;
        this.props = props;
        this.ssrf = ssrf;
        this.audit = audit;
    }

    public record Resolved(LlmProvider provider, ProviderSettings settings, String source, int priority, boolean enabled, String health) {
    }

    /** Platform defaults from environment variables. */
    Map<String, ProviderSettings> platform() {
        AppProperties.Providers p = props.providers();
        Map<String, ProviderSettings> m = new LinkedHashMap<>();
        if (notBlank(p.geminiApiKey())) m.put("gemini", new ProviderSettings("gemini", p.geminiApiKey(), null, p.geminiChatModel(), p.geminiEmbeddingModel(), null, null));
        if (notBlank(p.openaiApiKey())) m.put("openai", new ProviderSettings("openai", p.openaiApiKey(), null, null, null, null, null));
        if (notBlank(p.anthropicApiKey())) m.put("anthropic", new ProviderSettings("anthropic", p.anthropicApiKey(), null, null, null, null, null));
        if (notBlank(p.openrouterApiKey())) m.put("openrouter", new ProviderSettings("openrouter", p.openrouterApiKey(), null, null, null, null, null));
        if (notBlank(p.ollamaBaseUrl())) m.put("ollama", new ProviderSettings("ollama", null, p.ollamaBaseUrl(), null, null, null, null));
        if (notBlank(p.awsAccessKeyId()) && notBlank(p.awsSecretAccessKey()))
            m.put("bedrock", new ProviderSettings("bedrock", p.awsAccessKeyId(), null, null, null, p.awsRegion(), p.awsSecretAccessKey()));
        return m;
    }

    public List<Resolved> resolve(UUID tenantId) {
        Map<String, Resolved> out = new LinkedHashMap<>();
        platform().forEach((id, s) -> {
            Map<String, Object> h = platformHealth.getOrDefault(id, Map.of());
            out.put(id, new Resolved(catalog.get(id), s, "platform", DEFAULT_PRIORITY.getOrDefault(id, 100), true,
                    (String) h.getOrDefault("status", "UNKNOWN")));
        });
        for (ProviderConfig c : repo.findByTenantIdOrderByPriorityAsc(tenantId)) {
            LlmProvider p = catalog.get(c.getProvider());
            if (p == null) continue;
            String key = null;
            String secret = null;
            if (c.getApiKeyCipher() != null && crypto.configured()) {
                String plain = crypto.decrypt(c.getApiKeyCipher());
                if (c.getProvider().equals("bedrock") && plain.contains(":")) {
                    key = plain.substring(0, plain.indexOf(':'));
                    secret = plain.substring(plain.indexOf(':') + 1);
                } else {
                    key = plain;
                }
            }
            ProviderSettings base = out.containsKey(c.getProvider()) ? out.get(c.getProvider()).settings() : null;
            ProviderSettings s = new ProviderSettings(c.getProvider(),
                    key != null ? key : (base == null ? null : base.apiKey()),
                    c.getBaseUrl(), firstNonBlank(c.getChatModel(), base == null ? null : base.chatModel()),
                    firstNonBlank(c.getEmbeddingModel(), base == null ? null : base.embeddingModel()), c.getRegion(),
                    secret != null ? secret : (base == null ? null : base.secretKey()));
            out.put(c.getProvider(), new Resolved(p, s, "tenant", c.getPriority(), c.isEnabled(), c.getLastHealth()));
        }
        List<Resolved> list = new ArrayList<>(out.values());
        list.sort(Comparator.comparingInt(Resolved::priority));
        return list;
    }

    /** Ordered candidates for a call: the requested provider first, then healthy enabled providers by priority. */
    public List<GatewayRouter.Candidate> candidates(UUID tenantId, String preferred) {
        List<Resolved> all = resolve(tenantId).stream().filter(Resolved::enabled).toList();
        List<GatewayRouter.Candidate> out = new ArrayList<>();
        if (preferred != null && !preferred.isBlank()) {
            Resolved r = all.stream().filter(x -> x.provider().id().equals(preferred)).findFirst()
                    .orElseThrow(() -> ApiException.badRequest("Provider '" + preferred + "' is not configured"));
            out.add(new GatewayRouter.Candidate(r.provider(), r.settings()));
        }
        List<Resolved> healthyFirst = new ArrayList<>(all);
        healthyFirst.sort(Comparator.comparing((Resolved r) -> "DOWN".equals(r.health())).thenComparingInt(Resolved::priority));
        for (Resolved r : healthyFirst) {
            if (out.stream().noneMatch(c -> c.provider().id().equals(r.provider().id()))) out.add(new GatewayRouter.Candidate(r.provider(), r.settings()));
        }
        return out;
    }

    public Optional<Resolved> embeddingProvider(UUID tenantId) {
        return resolve(tenantId).stream().filter(Resolved::enabled)
                .filter(r -> r.provider().supportsEmbeddings(r.settings()))
                .filter(r -> !r.provider().id().equals("openrouter"))
                .findFirst();
    }

    public List<Map<String, Object>> views(UUID tenantId) {
        Map<String, Resolved> resolved = new LinkedHashMap<>();
        for (Resolved r : resolve(tenantId)) resolved.put(r.provider().id(), r);
        Map<String, ProviderConfig> rows = new LinkedHashMap<>();
        for (ProviderConfig c : repo.findByTenantIdOrderByPriorityAsc(tenantId)) rows.put(c.getProvider(), c);
        List<Map<String, Object>> out = new ArrayList<>();
        for (LlmProvider p : catalog.all()) {
            Resolved r = resolved.get(p.id());
            ProviderConfig row = rows.get(p.id());
            Map<String, Object> h = platformHealth.getOrDefault(p.id(), Map.of());
            out.add(Maps.of(
                    "provider", p.id(),
                    "configured", r != null,
                    "source", r == null ? "none" : r.source(),
                    "enabled", r != null && r.enabled(),
                    "priority", r == null ? DEFAULT_PRIORITY.getOrDefault(p.id(), 100) : r.priority(),
                    "chatModel", r == null ? p.defaultChatModel() : firstNonBlank(r.settings().chatModel(), p.defaultChatModel()),
                    "embeddingModel", r == null ? p.defaultEmbeddingModel() : firstNonBlank(r.settings().embeddingModel(), p.defaultEmbeddingModel()),
                    "baseUrl", r == null ? null : r.settings().baseUrl(),
                    "region", r == null ? null : r.settings().region(),
                    "apiKeyHint", row != null && row.getApiKeyHint() != null ? row.getApiKeyHint() : (r != null && r.settings().apiKey() != null ? SecretRedactor.mask(r.settings().apiKey()) : null),
                    "supportsStreaming", STREAMING.contains(p.id()),
                    "supportsEmbeddings", r != null ? p.supportsEmbeddings(r.settings()) && !p.id().equals("openrouter") : p.defaultEmbeddingModel() != null,
                    "health", row != null ? row.getLastHealth() : h.getOrDefault("status", "UNKNOWN"),
                    "healthLatencyMs", row != null ? row.getLastHealthMs() : h.get("latencyMs"),
                    "healthCheckedAt", row != null && row.getLastHealthAt() != null ? row.getLastHealthAt() : h.get("checkedAt"),
                    "healthError", h.get("error")));
        }
        return out;
    }

    public record Upsert(String provider, String apiKey, String secretKey, String baseUrl, String chatModel, String embeddingModel,
                         String region, Boolean enabled, Integer priority) {
    }

    public Map<String, Object> upsert(UUID tenantId, Upsert req) {
        LlmProvider p = catalog.get(req.provider());
        if (p == null) throw ApiException.badRequest("Unknown provider " + req.provider());
        if (req.baseUrl() != null && !req.baseUrl().isBlank()) ssrf.validate(req.baseUrl());
        ProviderConfig c = repo.findByTenantIdAndProvider(tenantId, p.id())
                .orElseGet(() -> ProviderConfig.create().setTenantId(tenantId).setProvider(p.id()).setDisplayName(p.id())
                        .setPriority(DEFAULT_PRIORITY.getOrDefault(p.id(), 100)));
        if (req.apiKey() != null && !req.apiKey().isBlank()) {
            if (!crypto.configured()) throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "Server encryption key is not configured; cannot store secrets");
            String plain = p.id().equals("bedrock") ? req.apiKey().trim() + ":" + (req.secretKey() == null ? "" : req.secretKey().trim()) : req.apiKey().trim();
            c.setApiKeyCipher(crypto.encrypt(plain));
            c.setApiKeyHint(SecretRedactor.mask(req.apiKey().trim()));
        }
        if (req.baseUrl() != null) c.setBaseUrl(req.baseUrl().isBlank() ? null : req.baseUrl().trim());
        if (req.chatModel() != null) c.setChatModel(req.chatModel().isBlank() ? null : req.chatModel().trim());
        if (req.embeddingModel() != null) c.setEmbeddingModel(req.embeddingModel().isBlank() ? null : req.embeddingModel().trim());
        if (req.region() != null) c.setRegion(req.region().isBlank() ? null : req.region().trim());
        if (req.enabled() != null) c.setEnabled(req.enabled());
        if (req.priority() != null) c.setPriority(Math.max(1, Math.min(1000, req.priority())));
        c.setLastHealth("UNKNOWN");
        repo.save(c);
        audit.record("PROVIDER_CONFIGURED", p.id(), "enabled=" + c.isEnabled() + " model=" + c.getChatModel() + " keyChanged=" + (req.apiKey() != null && !req.apiKey().isBlank()));
        return views(tenantId).stream().filter(v -> v.get("provider").equals(p.id())).findFirst().orElseThrow();
    }

    public void delete(UUID tenantId, String provider) {
        repo.findByTenantIdAndProvider(tenantId, provider).ifPresent(c -> {
            repo.delete(c);
            audit.record("PROVIDER_REMOVED", provider, null);
        });
    }

    /** Pings every resolved provider and records status + latency. */
    public List<Map<String, Object>> checkHealth(UUID tenantId) {
        List<Map<String, Object>> results = new ArrayList<>();
        for (Resolved r : resolve(tenantId)) {
            long t0 = System.nanoTime();
            String status;
            String error = null;
            try {
                r.provider().ping(r.settings());
                status = "UP";
            } catch (RuntimeException e) {
                status = "DOWN";
                error = SecretRedactor.redact(e.getMessage());
            }
            long ms = (System.nanoTime() - t0) / 1_000_000;
            if (r.source().equals("tenant")) {
                final String st = status;
                repo.findByTenantIdAndProvider(tenantId, r.provider().id()).ifPresent(c -> repo.save(
                        c.setLastHealth(st).setLastHealthAt(Instant.now()).setLastHealthMs(ms)));
            } else {
                platformHealth.put(r.provider().id(), Maps.of("status", status, "latencyMs", ms, "checkedAt", Instant.now(), "error", error));
            }
            results.add(Maps.of("provider", r.provider().id(), "status", status, "latencyMs", ms, "error", error));
        }
        return results;
    }

    static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }

    static String firstNonBlank(String a, String b) {
        return notBlank(a) ? a : b;
    }
}
