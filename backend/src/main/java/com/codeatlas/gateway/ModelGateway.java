package com.codeatlas.gateway;

import com.codeatlas.common.ApiException;
import com.codeatlas.config.AppProperties;
import com.codeatlas.engine.guard.SecretRedactor;
import com.codeatlas.engine.rag.HashingEmbedder;
import com.codeatlas.gateway.provider.ChatCall;
import com.codeatlas.gateway.provider.ChatResult;
import com.codeatlas.gateway.provider.GatewayRouter;
import com.codeatlas.gateway.provider.ProviderException;
import com.codeatlas.gateway.provider.StructuredOutput;
import com.codeatlas.tenant.Organization;
import com.codeatlas.tenant.OrganizationRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Single entry point for every model call in the platform: provider selection, retry and fallback, streaming,
 * structured output, tool calling, embeddings, quota enforcement, and token/cost/latency accounting.
 */
@Service
public class ModelGateway {

    public static final int EMBEDDING_DIMS = 768;
    private static final HashingEmbedder LOCAL_EMBEDDER = new HashingEmbedder(EMBEDDING_DIMS);

    private final ProviderService providers;
    private final GatewayRouter router;
    private final ModelUsageRepository usage;
    private final PricingService pricing;
    private final OrganizationRepository orgs;
    private final AppProperties props;

    public ModelGateway(ProviderService providers, GatewayRouter router, ModelUsageRepository usage, PricingService pricing,
                        OrganizationRepository orgs, AppProperties props) {
        this.providers = providers;
        this.router = router;
        this.usage = usage;
        this.pricing = pricing;
        this.orgs = orgs;
        this.props = props;
    }

    public record Request(String provider, String model, String system, List<ChatCall.Msg> messages, double temperature, int maxTokens,
                          boolean json, Map<String, Object> schema, List<StructuredOutput.ToolSpec> tools) {

        public static Request simple(String system, String user, int maxTokens) {
            return new Request(null, null, system, List.of(new ChatCall.Msg("user", user)), 0.2, maxTokens, false, null, null);
        }
    }

    public record Response(String text, String provider, String model, long inputTokens, long outputTokens, double costUsd,
                           long latencyMs, String fallbackFrom, List<Map<String, Object>> attempts, Map<String, Object> structured,
                           List<StructuredOutput.ToolCall> toolCalls, boolean usageEstimated) {
    }

    public boolean hasChatProvider(java.util.UUID tenantId) {
        return providers.resolve(tenantId).stream().anyMatch(ProviderService.Resolved::enabled);
    }

    public Response chat(Caller caller, Request req) {
        return execute(caller, req, null);
    }

    public Response stream(Caller caller, Request req, Consumer<String> onDelta) {
        if (req.schema() != null || (req.tools() != null && !req.tools().isEmpty())) {
            throw ApiException.badRequest("Streaming is not available together with structured output or tools");
        }
        return execute(caller, req, onDelta);
    }

    private Response execute(Caller caller, Request req, Consumer<String> onDelta) {
        enforceQuotas(caller);
        String system = req.system() == null ? "" : req.system();
        boolean json = req.json();
        if (req.tools() != null && !req.tools().isEmpty()) {
            system = (system + "\n\n" + StructuredOutput.toolInstructions(req.tools())).strip();
            json = true;
        }
        if (req.schema() != null) {
            system = (system + "\n\n" + StructuredOutput.schemaInstructions(req.schema())).strip();
            json = true;
        }
        int maxTokens = Math.max(16, Math.min(req.maxTokens() <= 0 ? 1024 : req.maxTokens(), 8192));
        ChatCall call = new ChatCall(blankToNull(req.model()), system, req.messages(), req.temperature(), maxTokens, json);
        List<GatewayRouter.Candidate> candidates = providers.candidates(caller.tenantId(), req.provider());
        long t0 = System.nanoTime();
        GatewayRouter.Routed routed;
        try {
            routed = onDelta == null
                    ? router.chat(candidates, call, (a, fb) -> record(caller, a, fb, "chat"))
                    : router.stream(candidates, call, (a, fb) -> record(caller, a, fb, "stream"), onDelta);
        } catch (ProviderException e) {
            throw new ApiException(e.status() == 429 ? HttpStatus.TOO_MANY_REQUESTS : HttpStatus.BAD_GATEWAY,
                    SecretRedactor.redact(e.getMessage()));
        }
        ChatResult r = routed.result();
        long totalIn = r.inputTokens();
        long totalOut = r.outputTokens();
        Map<String, Object> structured = null;
        List<StructuredOutput.ToolCall> toolCalls = null;
        String text = r.text();

        if (req.schema() != null) {
            StructuredOutput.Validation v = StructuredOutput.validate(text, req.schema());
            if (!v.valid()) {
                // one repair round-trip on the same provider
                List<ChatCall.Msg> repair = new ArrayList<>(req.messages());
                repair.add(new ChatCall.Msg("assistant", text));
                repair.add(new ChatCall.Msg("user", "Your reply did not match the schema: " + String.join("; ", v.errors()) + ". Reply again with corrected JSON only."));
                GatewayRouter.Routed again = router.chat(List.of(candidates.stream().filter(c -> c.provider().id().equals(routed.provider())).findFirst().orElse(candidates.get(0))),
                        new ChatCall(call.model(), system, repair, req.temperature(), maxTokens, true), (a, fb) -> record(caller, a, fb, "repair"));
                text = again.result().text();
                totalIn += again.result().inputTokens();
                totalOut += again.result().outputTokens();
                v = StructuredOutput.validate(text, req.schema());
                if (!v.valid()) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "Model output failed schema validation: " + String.join("; ", v.errors()));
            }
            structured = v.value();
        }
        if (req.tools() != null && !req.tools().isEmpty()) {
            try {
                toolCalls = StructuredOutput.parseToolCalls(text, req.tools());
                Map<String, Object> m = com.codeatlas.engine.json.Json.parseObject(StructuredOutput.extractJson(text));
                text = m.get("content") == null ? "" : m.get("content").toString();
            } catch (IllegalArgumentException e) {
                throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "Invalid tool call from model: " + e.getMessage());
            }
        }
        List<Map<String, Object>> attempts = routed.attempts().stream().map(a -> com.codeatlas.common.Maps.of(
                "provider", a.provider(), "model", a.model(), "success", a.success(), "latencyMs", a.latencyMs(),
                "error", a.error() == null ? null : SecretRedactor.redact(a.error()))).toList();
        long latency = (System.nanoTime() - t0) / 1_000_000;
        return new Response(text, routed.provider(), r.model(), totalIn, totalOut, pricing.cost(routed.provider(), r.model(), totalIn, totalOut),
                latency, routed.fallbackFrom(), attempts, structured, toolCalls, r.usageEstimated());
    }

    public record Embeddings(List<float[]> vectors, String embedder) {
    }

    /** Embeds with the tenant's first embedding-capable provider; falls back to the local lexical embedder. */
    public Embeddings embed(Caller caller, List<String> texts, boolean query) {
        var resolved = providers.embeddingProvider(caller.tenantId());
        if (resolved.isPresent()) {
            var r = resolved.get();
            String model = r.settings().embeddingModel() != null ? r.settings().embeddingModel() : r.provider().defaultEmbeddingModel();
            String name = r.provider().id() + ":" + model;
            List<float[]> out = new ArrayList<>();
            long t0 = System.nanoTime();
            try {
                for (int i = 0; i < texts.size(); i += 64) {
                    out.addAll(r.provider().embed(r.settings(), texts.subList(i, Math.min(texts.size(), i + 64)), EMBEDDING_DIMS, query));
                }
                long tokens = texts.stream().mapToLong(com.codeatlas.engine.rag.Tokenizer::estimateTokens).sum();
                saveUsage(caller, r.provider().id(), model, "embed", tokens, 0, (System.nanoTime() - t0) / 1_000_000, true, null, null);
                return new Embeddings(out, name);
            } catch (ProviderException e) {
                saveUsage(caller, r.provider().id(), model, "embed", 0, 0, (System.nanoTime() - t0) / 1_000_000, false, e.getMessage(), null);
                throw new ApiException(HttpStatus.BAD_GATEWAY, "Embedding provider failed: " + SecretRedactor.redact(e.getMessage()));
            }
        }
        List<float[]> out = new ArrayList<>();
        for (String t : texts) out.add(LOCAL_EMBEDDER.embed(t));
        return new Embeddings(out, "local:hashing-768");
    }

    /** Embeds with a specific embedder name (used at query time so query and documents share a vector space). */
    public float[] embedQueryWith(Caller caller, String embedder, String text) {
        if (embedder == null || embedder.startsWith("local:")) return LOCAL_EMBEDDER.embed(text);
        Embeddings e = embed(caller, List.of(text), true);
        if (!e.embedder().equals(embedder)) {
            throw new ApiException(HttpStatus.CONFLICT, "Documents were embedded with " + embedder + " but the active embedder is "
                    + e.embedder() + ". Re-index documents from the Documents page.");
        }
        return e.vectors().get(0);
    }

    private void enforceQuotas(Caller caller) {
        Instant dayStart = LocalDate.now(ZoneOffset.UTC).atStartOfDay().toInstant(ZoneOffset.UTC);
        if (caller.demo() && usage.countByTenantIdAndUserIdAndCreatedAtAfter(caller.tenantId(), caller.userId(), dayStart) >= props.demo().dailyLlmCalls()) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "Daily model-call limit for the demo account reached. It resets at 00:00 UTC.");
        }
        Organization org = orgs.findById(caller.tenantId()).orElse(null);
        if (org != null) {
            Instant monthStart = LocalDate.now(ZoneOffset.UTC).withDayOfMonth(1).atStartOfDay().toInstant(ZoneOffset.UTC);
            long used = usage.tokensSince(caller.tenantId(), monthStart);
            if (used >= org.getMonthlyTokenBudget()) {
                throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "Monthly token budget of " + org.getMonthlyTokenBudget()
                        + " tokens is exhausted. An administrator can raise it.");
            }
        }
    }

    private void record(Caller caller, GatewayRouter.Attempt a, String fallbackFrom, String op) {
        long in = a.result() == null ? 0 : a.result().inputTokens();
        long out = a.result() == null ? 0 : a.result().outputTokens();
        saveUsage(caller, a.provider(), a.model(), op, in, out, a.latencyMs(), a.success(), a.error(), fallbackFrom);
    }

    private void saveUsage(Caller caller, String provider, String model, String op, long in, long out, long latency, boolean ok,
                           String error, String fallbackFrom) {
        usage.save(ModelUsage.create().setTenantId(caller.tenantId()).setUserId(caller.userId()).setProvider(provider)
                .setModel(model == null ? "unknown" : model).setOperation(op).setFeature(caller.feature() == null ? "api" : caller.feature())
                .setInputTokens(in).setOutputTokens(out).setCostUsd(BigDecimal.valueOf(pricing.cost(provider, model, in, out)))
                .setLatencyMs(latency).setSuccess(ok).setError(error == null ? null : truncate(SecretRedactor.redact(error), 300))
                .setFallbackFrom(fallbackFrom));
    }

    static String truncate(String s, int n) {
        return s.length() <= n ? s : s.substring(0, n);
    }

    static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }
}
