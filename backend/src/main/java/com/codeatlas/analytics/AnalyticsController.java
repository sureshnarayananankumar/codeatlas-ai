package com.codeatlas.analytics;

import com.codeatlas.agents.AgentRun;
import com.codeatlas.agents.AgentRunEvent;
import com.codeatlas.agents.AgentRunEventRepository;
import com.codeatlas.agents.AgentRunRepository;
import com.codeatlas.agents.ApprovalRepository;
import com.codeatlas.audit.SecurityEventRepository;
import com.codeatlas.code.CodeRepositoryRepository;
import com.codeatlas.common.Maps;
import com.codeatlas.documents.SourceDocumentRepository;
import com.codeatlas.engine.eval.Stats;
import com.codeatlas.gateway.ModelUsage;
import com.codeatlas.gateway.ModelUsageRepository;
import com.codeatlas.gateway.PricingService;
import com.codeatlas.gateway.ProviderService;
import com.codeatlas.rag.ChunkStore;
import com.codeatlas.security.CurrentUser;
import com.codeatlas.tenant.OrganizationRepository;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;

/** AI usage and cost analytics, agent monitoring and the executive dashboard summary. */
@Tag(name = "Analytics and monitoring")
@RestController
@RequestMapping("/api")
public class AnalyticsController {

    private final ModelUsageRepository usage;
    private final AgentRunRepository runs;
    private final AgentRunEventRepository events;
    private final ApprovalRepository approvals;
    private final SourceDocumentRepository docs;
    private final CodeRepositoryRepository repos;
    private final ChunkStore chunks;
    private final ProviderService providers;
    private final PricingService pricing;
    private final SecurityEventRepository securityEvents;
    private final OrganizationRepository orgs;

    public AnalyticsController(ModelUsageRepository usage, AgentRunRepository runs, AgentRunEventRepository events, ApprovalRepository approvals,
                               SourceDocumentRepository docs, CodeRepositoryRepository repos, ChunkStore chunks, ProviderService providers,
                               PricingService pricing, SecurityEventRepository securityEvents, OrganizationRepository orgs) {
        this.usage = usage;
        this.runs = runs;
        this.events = events;
        this.approvals = approvals;
        this.docs = docs;
        this.repos = repos;
        this.chunks = chunks;
        this.providers = providers;
        this.pricing = pricing;
        this.securityEvents = securityEvents;
        this.orgs = orgs;
    }

    @GetMapping("/analytics/usage")
    public Map<String, Object> usage(@RequestParam(defaultValue = "30") int days) {
        UUID t = CurrentUser.get().tenantId();
        int d = Math.max(1, Math.min(90, days));
        List<ModelUsage> rows = usage.findByTenantIdAndCreatedAtAfterOrderByCreatedAtAsc(t, Instant.now().minus(d, ChronoUnit.DAYS));
        Map<String, Object> totals = summarize(rows);
        Map<String, Object> daily = new TreeMap<>();
        for (int i = d - 1; i >= 0; i--) daily.put(LocalDate.now(ZoneOffset.UTC).minusDays(i).toString(), Maps.of("calls", 0, "tokens", 0L, "costUsd", 0.0));
        for (ModelUsage u : rows) {
            String day = u.getCreatedAt().atZone(ZoneOffset.UTC).toLocalDate().toString();
            @SuppressWarnings("unchecked") Map<String, Object> m = (Map<String, Object>) daily.get(day);
            if (m == null) continue;
            m.put("calls", (int) m.get("calls") + 1);
            m.put("tokens", (long) m.get("tokens") + u.getInputTokens() + u.getOutputTokens());
            m.put("costUsd", Stats.round((double) m.get("costUsd") + u.getCostUsd().doubleValue(), 8));
        }
        long monthTokens = usage.tokensSince(t, LocalDate.now(ZoneOffset.UTC).withDayOfMonth(1).atStartOfDay().toInstant(ZoneOffset.UTC));
        long budget = orgs.findById(t).map(o -> o.getMonthlyTokenBudget()).orElse(0L);
        List<String> unpriced = rows.stream().filter(u -> u.isSuccess() && !pricing.priced(u.getProvider(), u.getModel()))
                .map(u -> u.getProvider() + "/" + u.getModel()).distinct().toList();
        return Maps.of("days", d, "totals", totals, "byProvider", group(rows, ModelUsage::getProvider), "byModel", group(rows, u -> u.getProvider() + "/" + u.getModel()),
                "byFeature", group(rows, ModelUsage::getFeature), "daily", daily,
                "budget", Maps.of("monthlyTokenBudget", budget, "usedThisMonth", monthTokens, "percent", budget == 0 ? 0 : Stats.round(100.0 * monthTokens / budget, 2)),
                "unpricedModels", unpriced);
    }

    static Map<String, Object> summarize(List<ModelUsage> rows) {
        long in = rows.stream().mapToLong(ModelUsage::getInputTokens).sum();
        long out = rows.stream().mapToLong(ModelUsage::getOutputTokens).sum();
        double cost = rows.stream().mapToDouble(u -> u.getCostUsd().doubleValue()).sum();
        long errors = rows.stream().filter(u -> !u.isSuccess()).count();
        long fallbacks = rows.stream().filter(u -> u.getFallbackFrom() != null && u.isSuccess()).count();
        List<Double> lat = rows.stream().filter(ModelUsage::isSuccess).map(u -> (double) u.getLatencyMs()).toList();
        return Maps.of("calls", rows.size(), "inputTokens", in, "outputTokens", out, "costUsd", Stats.round(cost, 6), "errors", errors,
                "errorRate", rows.isEmpty() ? 0 : Stats.round((double) errors / rows.size(), 4), "fallbacks", fallbacks,
                "p50LatencyMs", Stats.percentile(lat, 50), "p95LatencyMs", Stats.percentile(lat, 95));
    }

    static List<Map<String, Object>> group(List<ModelUsage> rows, Function<ModelUsage, String> key) {
        Map<String, List<ModelUsage>> g = new LinkedHashMap<>();
        for (ModelUsage u : rows) g.computeIfAbsent(key.apply(u), k -> new ArrayList<>()).add(u);
        List<Map<String, Object>> out = new ArrayList<>();
        g.forEach((k, v) -> {
            Map<String, Object> m = summarize(v);
            m.put("key", k);
            out.add(m);
        });
        out.sort((a, b) -> Double.compare((double) b.get("costUsd"), (double) a.get("costUsd")));
        return out;
    }

    @GetMapping("/monitoring/agents")
    public Map<String, Object> agents(@RequestParam(defaultValue = "7") int days) {
        UUID t = CurrentUser.get().tenantId();
        List<AgentRun> list = runs.findByTenantIdAndStartedAtAfter(t, Instant.now().minus(Math.max(1, Math.min(90, days)), ChronoUnit.DAYS));
        Map<String, Long> byStatus = new TreeMap<>();
        Map<String, Long> byWorkflow = new TreeMap<>();
        Map<String, Long> toolCalls = new TreeMap<>();
        Map<String, long[]> agentOutcomes = new TreeMap<>();
        List<Double> durations = new ArrayList<>();
        long approvalsRequested = 0;
        for (AgentRun r : list) {
            byStatus.merge(r.getStatus(), 1L, Long::sum);
            byWorkflow.merge(r.getWorkflow(), 1L, Long::sum);
            if (r.getDurationMs() != null) durations.add(r.getDurationMs().doubleValue());
            for (AgentRunEvent e : events.findByRunIdOrderBySeqAsc(r.getId())) {
                switch (e.getType()) {
                    case "TOOL_CALLED" -> toolCalls.merge(e.getTool(), 1L, Long::sum);
                    case "AGENT_COMPLETED" -> agentOutcomes.computeIfAbsent(e.getAgent(), k -> new long[3])[0]++;
                    case "AGENT_FAILED" -> agentOutcomes.computeIfAbsent(e.getAgent(), k -> new long[3])[1]++;
                    case "RETRY", "FALLBACK" -> agentOutcomes.computeIfAbsent(e.getAgent() == null ? "supervisor" : e.getAgent(), k -> new long[3])[2]++;
                    case "APPROVAL_REQUESTED" -> approvalsRequested++;
                    default -> {
                    }
                }
            }
        }
        long finished = list.stream().filter(r -> r.getFinishedAt() != null).count();
        long succeeded = byStatus.getOrDefault("SUCCEEDED", 0L);
        List<Map<String, Object>> perAgent = new ArrayList<>();
        agentOutcomes.forEach((a, v) -> perAgent.add(Maps.of("agent", a, "completed", v[0], "failed", v[1], "retriesOrFallbacks", v[2])));
        return Maps.of("runs", list.size(), "byStatus", byStatus, "byWorkflow", byWorkflow, "successRate", finished == 0 ? 0 : Stats.round((double) succeeded / finished, 3),
                "p50DurationMs", Stats.percentile(durations, 50), "p95DurationMs", Stats.percentile(durations, 95), "toolCalls", toolCalls, "perAgent", perAgent,
                "approvalsRequested", approvalsRequested, "pendingApprovals", approvals.findByTenantIdAndStatusOrderByCreatedAtDesc(t, "PENDING").size(),
                "recentFailures", list.stream().filter(r -> "FAILED".equals(r.getStatus()) || "PARTIAL".equals(r.getStatus())).limit(10)
                        .map(r -> Maps.of("id", r.getId(), "workflow", r.getWorkflow(), "status", r.getStatus(), "error", r.getError(), "startedAt", r.getStartedAt())).toList());
    }

    @GetMapping("/dashboard/summary")
    public Map<String, Object> dashboard() {
        UUID t = CurrentUser.get().tenantId();
        Instant week = Instant.now().minus(7, ChronoUnit.DAYS);
        List<AgentRun> recent = runs.findTop100ByTenantIdOrderByStartedAtDesc(t);
        List<AgentRun> weekRuns = recent.stream().filter(r -> r.getStartedAt().isAfter(week)).toList();
        long finished = weekRuns.stream().filter(r -> r.getFinishedAt() != null).count();
        long ok = weekRuns.stream().filter(r -> "SUCCEEDED".equals(r.getStatus())).count();
        List<ModelUsage> month = usage.findByTenantIdAndCreatedAtAfterOrderByCreatedAtAsc(t, Instant.now().minus(30, ChronoUnit.DAYS));
        return Maps.of("documents", docs.findByTenantIdAndKindOrderByCreatedAtDesc(t, "doc").size(), "repositories", repos.findByTenantIdOrderByCreatedAtDesc(t).size(),
                "chunks", chunks.stats(t), "agentRuns7d", weekRuns.size(), "agentSuccessRate7d", finished == 0 ? 0 : Stats.round((double) ok / finished, 3),
                "usage30d", summarize(month), "providers", providers.views(t).stream().map(v -> Maps.of("provider", v.get("provider"),
                        "configured", v.get("configured"), "health", v.get("health"))).toList(),
                "securityEvents", securityEvents.findTop100ByTenantIdOrderByAtDesc(t).size(),
                "recentRuns", recent.stream().limit(6).map(r -> Maps.of("id", r.getId(), "workflow", r.getWorkflow(), "status", r.getStatus(),
                        "startedAt", r.getStartedAt(), "durationMs", r.getDurationMs())).toList());
    }
}
