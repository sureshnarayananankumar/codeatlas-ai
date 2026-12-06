package com.codeatlas.gateway;

import com.codeatlas.audit.AuditService;
import com.codeatlas.common.ApiException;
import com.codeatlas.common.Jsons;
import com.codeatlas.common.Maps;
import com.codeatlas.engine.eval.Stats;
import com.codeatlas.eval.EvalRun;
import com.codeatlas.eval.EvalRunRepository;
import com.codeatlas.gateway.provider.ChatCall;
import com.codeatlas.gateway.provider.StructuredOutput;
import com.codeatlas.security.AuthUser;
import com.codeatlas.security.CurrentUser;
import com.codeatlas.security.Role;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Tag(name = "Model gateway")
@RestController
@RequestMapping("/api/gateway")
public class GatewayController {

    private final ModelGateway gateway;
    private final ProviderService providers;
    private final PricingService pricing;
    private final ModelUsageRepository usage;
    private final EvalRunRepository evalRuns;
    private final AuditService audit;

    public GatewayController(ModelGateway gateway, ProviderService providers, PricingService pricing, ModelUsageRepository usage,
                             EvalRunRepository evalRuns, AuditService audit) {
        this.gateway = gateway;
        this.providers = providers;
        this.pricing = pricing;
        this.usage = usage;
        this.evalRuns = evalRuns;
        this.audit = audit;
    }

    public record MessageDto(@NotBlank String role, @NotBlank @Size(max = 32000) String content) {
    }

    public record ToolDto(@NotBlank String name, String description, Map<String, Object> parameters) {
    }

    public record ChatRequest(String provider, String model, @Size(max = 8000) String system, @NotEmpty @Size(max = 50) List<@Valid MessageDto> messages,
                              Double temperature, Integer maxTokens, Boolean json, Map<String, Object> schema, List<ToolDto> tools) {

        ModelGateway.Request toGateway() {
            List<ChatCall.Msg> msgs = messages.stream().map(m -> {
                String role = m.role().equals("assistant") ? "assistant" : "user";
                return new ChatCall.Msg(role, m.content());
            }).toList();
            List<StructuredOutput.ToolSpec> t = tools == null ? null : tools.stream()
                    .map(x -> new StructuredOutput.ToolSpec(x.name(), x.description() == null ? "" : x.description(),
                            x.parameters() == null ? Map.of() : x.parameters())).toList();
            return new ModelGateway.Request(provider, model, system, msgs, temperature == null ? 0.3 : Math.max(0, Math.min(1.5, temperature)),
                    maxTokens == null ? 1024 : maxTokens, Boolean.TRUE.equals(json), schema, t);
        }
    }

    @GetMapping("/providers")
    public List<Map<String, Object>> providers() {
        return providers.views(CurrentUser.get().tenantId());
    }

    @PutMapping("/providers/{provider}")
    public Map<String, Object> configure(@PathVariable String provider, @RequestBody ProviderService.Upsert body) {
        CurrentUser.require(Role.ADMIN);
        ProviderService.Upsert req = new ProviderService.Upsert(provider, body.apiKey(), body.secretKey(), body.baseUrl(), body.chatModel(),
                body.embeddingModel(), body.region(), body.enabled(), body.priority());
        return providers.upsert(CurrentUser.get().tenantId(), req);
    }

    @DeleteMapping("/providers/{provider}")
    public Map<String, Object> remove(@PathVariable String provider) {
        CurrentUser.require(Role.ADMIN);
        providers.delete(CurrentUser.get().tenantId(), provider);
        return Map.of("removed", provider);
    }

    @PostMapping("/providers/health")
    public List<Map<String, Object>> health() {
        return providers.checkHealth(CurrentUser.get().tenantId());
    }

    @PostMapping("/chat")
    public ModelGateway.Response chat(@Valid @RequestBody ChatRequest req) {
        return gateway.chat(Caller.current("gateway"), req.toGateway());
    }

    /** Server-sent events: {@code delta} events with text, then one {@code done} event with usage, or {@code error}. */
    @PostMapping(value = "/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@Valid @RequestBody ChatRequest req) {
        Caller caller = Caller.current("gateway-stream");
        SseEmitter emitter = new SseEmitter(120_000L);
        ModelGateway.Request gr = req.toGateway();
        Thread.ofVirtual().name("gateway-stream").start(() -> {
            try {
                ModelGateway.Response r = gateway.stream(caller, gr, delta -> {
                    try {
                        emitter.send(SseEmitter.event().name("delta").data(Map.of("text", delta)));
                    } catch (IOException e) {
                        throw new IllegalStateException("client disconnected");
                    }
                });
                emitter.send(SseEmitter.event().name("done").data(Maps.of("provider", r.provider(), "model", r.model(),
                        "inputTokens", r.inputTokens(), "outputTokens", r.outputTokens(), "costUsd", r.costUsd(),
                        "latencyMs", r.latencyMs(), "fallbackFrom", r.fallbackFrom())));
                emitter.complete();
            } catch (Exception e) {
                try {
                    emitter.send(SseEmitter.event().name("error").data(Map.of("message",
                            e instanceof ApiException ? e.getMessage() : "Streaming failed")));
                    emitter.complete();
                } catch (IOException | IllegalStateException ignored) {
                    emitter.completeWithError(e);
                }
            }
        });
        return emitter;
    }

    @GetMapping("/prices")
    public List<Map<String, Object>> prices() {
        return pricing.list();
    }

    public record PriceRequest(@NotBlank String provider, @NotBlank String model, @DecimalMin("0") BigDecimal inputPerMillion,
                               @DecimalMin("0") BigDecimal outputPerMillion, @NotBlank String source) {
    }

    @PutMapping("/prices")
    public List<Map<String, Object>> setPrice(@Valid @RequestBody PriceRequest req) {
        CurrentUser.require(Role.ADMIN);
        pricing.upsert(req.provider(), req.model(), req.inputPerMillion(), req.outputPerMillion(), req.source());
        audit.record("PRICE_UPDATED", req.provider() + "/" + req.model(), "in=" + req.inputPerMillion() + " out=" + req.outputPerMillion());
        return pricing.list();
    }

    public record BenchmarkRequest(@NotEmpty List<String> providers, @Min(1) @Max(5) int repeats) {
    }

    private static final List<String> BENCH_PROMPTS = List.of(
            "In one sentence, what is reciprocal rank fusion?",
            "Return a JSON object {\"language\": <string>, \"paradigm\": <string>} describing Java.",
            "List three risks of executing model-generated code, as short bullet points.");

    /** Runs a fixed prompt set against each selected provider and records latency, tokens, cost and success. */
    @PostMapping("/benchmark")
    public Map<String, Object> benchmark(@Valid @RequestBody BenchmarkRequest req) {
        AuthUser me = CurrentUser.get();
        int repeats = me.isDemo() ? Math.min(req.repeats(), 2) : req.repeats();
        Caller caller = Caller.current("model-benchmark");
        List<Map<String, Object>> rows = new ArrayList<>();
        for (String p : req.providers()) {
            List<Double> lat = new ArrayList<>();
            long in = 0, out = 0;
            double cost = 0;
            int ok = 0, total = 0;
            String model = null;
            List<String> errors = new ArrayList<>();
            for (int i = 0; i < repeats; i++) {
                for (String prompt : BENCH_PROMPTS) {
                    total++;
                    try {
                        ModelGateway.Request r = new ModelGateway.Request(p, null, "Be concise.", List.of(new ChatCall.Msg("user", prompt)),
                                0, 200, prompt.contains("JSON"), null, null);
                        ModelGateway.Response resp = gateway.chat(caller, r);
                        if (resp.fallbackFrom() != null) {
                            errors.add("fell back to " + resp.provider());
                            continue;
                        }
                        ok++;
                        lat.add((double) resp.latencyMs());
                        in += resp.inputTokens();
                        out += resp.outputTokens();
                        cost += resp.costUsd();
                        model = resp.model();
                    } catch (ApiException e) {
                        errors.add(e.getMessage());
                    }
                }
            }
            rows.add(Maps.of("provider", p, "model", model, "calls", total, "succeeded", ok,
                    "successRate", total == 0 ? 0 : Stats.round((double) ok / total, 3),
                    "p50LatencyMs", Stats.round(Stats.percentile(lat, 50), 1), "p95LatencyMs", Stats.round(Stats.percentile(lat, 95), 1),
                    "avgInputTokens", ok == 0 ? 0 : in / ok, "avgOutputTokens", ok == 0 ? 0 : out / ok,
                    "totalCostUsd", Stats.round(cost, 6), "priced", model != null && pricing.priced(p, model),
                    "errors", errors.stream().distinct().limit(3).toList()));
        }
        Map<String, Object> results = Maps.of("prompts", BENCH_PROMPTS, "repeats", repeats, "rows", rows, "at", Instant.now());
        evalRuns.save(EvalRun.create().setTenantId(me.tenantId()).setUserId(me.userId()).setKind("MODEL_BENCH").setStatus("SUCCEEDED")
                .setConfig(Jsons.write(Map.of("providers", req.providers(), "repeats", repeats))).setResults(Jsons.write(results))
                .setFinishedAt(Instant.now()));
        return results;
    }

    @GetMapping("/usage/recent")
    public List<Map<String, Object>> recent() {
        return usage.findTop50ByTenantIdOrderByCreatedAtDesc(CurrentUser.get().tenantId()).stream().map(u -> Maps.of(
                "provider", u.getProvider(), "model", u.getModel(), "operation", u.getOperation(), "feature", u.getFeature(),
                "inputTokens", u.getInputTokens(), "outputTokens", u.getOutputTokens(), "costUsd", u.getCostUsd(),
                "latencyMs", u.getLatencyMs(), "success", u.isSuccess(), "error", u.getError(), "fallbackFrom", u.getFallbackFrom(),
                "at", u.getCreatedAt())).toList();
    }

}
