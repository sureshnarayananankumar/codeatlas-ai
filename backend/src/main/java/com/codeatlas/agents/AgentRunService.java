package com.codeatlas.agents;

import com.codeatlas.audit.AuditService;
import com.codeatlas.common.ApiException;
import com.codeatlas.common.Jsons;
import com.codeatlas.common.Maps;
import com.codeatlas.config.AppProperties;
import com.codeatlas.engine.agent.AgentContext;
import com.codeatlas.engine.agent.ExecutionBudget;
import com.codeatlas.engine.agent.Plan;
import com.codeatlas.engine.agent.RunEvent;
import com.codeatlas.engine.agent.Supervisor;
import com.codeatlas.engine.guard.PromptInjectionDetector;
import com.codeatlas.engine.guard.SecretRedactor;
import com.codeatlas.gateway.Caller;
import com.codeatlas.gateway.ModelGateway;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Starts workflow runs on virtual threads, persists every event as the execution trace, streams events to the UI,
 * optionally publishes them to Kafka, and enforces per-tenant concurrency, demo quotas, budgets and idempotency.
 */
@Service
public class AgentRunService {

    private static final Logger log = LoggerFactory.getLogger(AgentRunService.class);
    public static final String TOPIC = "codeatlas.agent-events";

    private final AgentRunRepository runs;
    private final AgentRunEventRepository events;
    private final AgentRegistry registry;
    private final ApprovalService approvals;
    private final RunEventHub hub;
    private final ModelGateway gateway;
    private final AppProperties props;
    private final AuditService audit;
    private final PromptInjectionDetector injection;
    private final ObjectProvider<KafkaTemplate<?, ?>> kafka;
    private final Set<UUID> cancelled = ConcurrentHashMap.newKeySet();

    public AgentRunService(AgentRunRepository runs, AgentRunEventRepository events, AgentRegistry registry, ApprovalService approvals,
                           RunEventHub hub, ModelGateway gateway, AppProperties props, AuditService audit, PromptInjectionDetector injection,
                           ObjectProvider<KafkaTemplate<?, ?>> kafka) {
        this.runs = runs;
        this.events = events;
        this.registry = registry;
        this.approvals = approvals;
        this.hub = hub;
        this.gateway = gateway;
        this.props = props;
        this.audit = audit;
        this.injection = injection;
        this.kafka = kafka;
    }

    static final class RunCancelledException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        RunCancelledException() {
            super("Run cancelled by user");
        }
    }

    /** Marks runs orphaned by a restart as failed so the dashboard never shows ghosts. */
    @EventListener(ApplicationReadyEvent.class)
    public void recoverOrphans() {
        for (AgentRun r : runs.findByStatusIn(List.of("RUNNING", "WAITING_APPROVAL"))) {
            runs.save(r.setStatus("FAILED").setError("Interrupted by server restart").setFinishedAt(Instant.now()));
        }
    }

    public AgentRun start(Caller caller, String workflow, Map<String, Object> inputs, String idempotencyKey) {
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            var existing = runs.findByTenantIdAndUserIdAndIdempotencyKey(caller.tenantId(), caller.userId(), idempotencyKey);
            if (existing.isPresent()) return existing.get();
        }
        for (Object v : inputs.values()) {
            if (v instanceof String s && injection.analyze(s).blocked()) {
                audit.securityEvent(caller.tenantId(), "PROMPT_INJECTION_BLOCKED", injection.analyze(s).score(), "agent input");
                throw ApiException.badRequest("Input was blocked by prompt-injection protection");
            }
        }
        if (runs.countByTenantIdAndStatus(caller.tenantId(), "RUNNING") >= props.agents().maxConcurrentRunsPerTenant()) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "Too many concurrent runs for this organisation; wait for one to finish");
        }
        if (caller.demo()) {
            Instant dayStart = LocalDate.now(ZoneOffset.UTC).atStartOfDay().toInstant(ZoneOffset.UTC);
            if (runs.countByTenantIdAndUserIdAndStartedAtAfter(caller.tenantId(), caller.userId(), dayStart) >= props.demo().dailyAgentRuns()) {
                throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "Daily agent-run limit for the demo account reached");
            }
        }
        Plan plan = WorkflowCatalog.plan(workflow, inputs);
        AgentRun run = runs.save(AgentRun.create().setTenantId(caller.tenantId()).setUserId(caller.userId()).setWorkflow(workflow)
                .setGoal(plan.goal()).setInputs(Jsons.write(inputs)).setStatus("RUNNING")
                .setIdempotencyKey(idempotencyKey == null || idempotencyKey.isBlank() ? null : idempotencyKey));
        audit.record("AGENT_RUN_STARTED", workflow, "run=" + run.getId());
        UUID runId = run.getId();
        Thread.ofVirtual().name("agent-run-" + runId).start(() -> execute(runId, caller, plan));
        return run;
    }

    void execute(UUID runId, Caller caller, Plan plan) {
        long t0 = System.nanoTime();
        AppProperties.Agents a = props.agents();
        ExecutionBudget budget = new ExecutionBudget(a.maxSteps(), a.maxToolCalls(), a.maxDepth(), a.maxTokens(), Duration.ofSeconds(a.timeoutSeconds()));
        AgentContext ctx = new AgentContext(runId.toString(), caller.tenantId().toString(),
                new GatewayLlmClient(gateway, caller.withFeature("agents")), budget, registry.policy(), registry.tools(),
                approvals.gateFor(caller.tenantId()), ev -> onEvent(runId, ev));
        ctx.shared().put("caller", caller.withFeature("agents"));
        ctx.shared().put("demo", caller.demo());
        Supervisor supervisor = new Supervisor(registry.agents());
        Supervisor.RunResult result;
        try {
            result = supervisor.execute(plan, ctx);
        } catch (RunCancelledException e) {
            result = new Supervisor.RunResult("CANCELLED", "Run cancelled by user", List.of(), 0, e.getMessage());
        } catch (RuntimeException e) {
            log.error("Run {} crashed", runId, e);
            result = new Supervisor.RunResult("FAILED", "Run failed", List.of(), 0, e.getClass().getSimpleName());
        }
        final Supervisor.RunResult res = result;
        runs.findById(runId).ifPresent(r -> runs.save(r.setStatus(cancelled.remove(runId) ? "CANCELLED" : res.status())
                .setSummary(SecretRedactor.redact(res.summary())).setError(res.error() == null ? null : truncate(res.error(), 500))
                .setTotalTokens(budget.tokensUsed()).setToolCalls(budget.toolCallsUsed()).setSteps(budget.stepsUsed())
                .setFinishedAt(Instant.now()).setDurationMs((System.nanoTime() - t0) / 1_000_000)));
        hub.publish(runId, "status", Maps.of("status", res.status(), "summary", res.summary()));
        hub.complete(runId);
    }

    void onEvent(UUID runId, RunEvent ev) {
        if (cancelled.contains(runId) && ev.type() != RunEvent.Type.RUN_FAILED && ev.type() != RunEvent.Type.AGENT_FAILED) {
            throw new RunCancelledException();
        }
        String data = SecretRedactor.redact(Jsons.write(ev.data()));
        if (data != null && data.length() > 20_000) data = data.substring(0, 20_000);
        events.save(AgentRunEvent.create().setRunId(runId).setSeq(ev.seq()).setType(ev.type().name()).setAgent(ev.agent()).setTool(ev.tool())
                .setMessage(truncate(ev.message(), 4000)).setData(data).setDurationMs(ev.durationMs()).setAt(ev.at()));
        if (ev.type() == RunEvent.Type.APPROVAL_REQUESTED) {
            runs.findById(runId).ifPresent(r -> runs.save(r.setStatus("WAITING_APPROVAL")));
        } else if (ev.type() == RunEvent.Type.APPROVAL_DECIDED) {
            runs.findById(runId).ifPresent(r -> runs.save(r.setStatus("RUNNING")));
        }
        Map<String, Object> payload = view(ev);
        hub.publish(runId, "event", payload);
        if (props.integrations().kafkaEnabled()) {
            KafkaTemplate<?, ?> raw = kafka.getIfAvailable();
            if (raw != null) {
                try {
                    @SuppressWarnings("unchecked") KafkaTemplate<String, String> k = (KafkaTemplate<String, String>) raw;
                    k.send(TOPIC, runId.toString(), Jsons.write(payload));
                } catch (RuntimeException e) {
                    log.warn("Kafka publish failed: {}", e.getMessage());
                }
            }
        }
    }

    public void cancel(UUID tenantId, UUID runId) {
        AgentRun r = runs.findByIdAndTenantId(runId, tenantId).orElseThrow(() -> ApiException.notFound("Run"));
        if (!List.of("RUNNING", "WAITING_APPROVAL").contains(r.getStatus())) throw new ApiException(HttpStatus.CONFLICT, "Run is not active");
        cancelled.add(runId);
        approvals.rejectAll(runId);
        audit.record("AGENT_RUN_CANCELLED", r.getWorkflow(), "run=" + runId);
    }

    public static Map<String, Object> view(RunEvent ev) {
        return Maps.of("seq", ev.seq(), "at", ev.at(), "type", ev.type().name(), "agent", ev.agent(), "tool", ev.tool(),
                "message", ev.message(), "data", ev.data(), "durationMs", ev.durationMs());
    }

    public static Map<String, Object> view(AgentRunEvent ev) {
        return Maps.of("seq", ev.getSeq(), "at", ev.getAt(), "type", ev.getType(), "agent", ev.getAgent(), "tool", ev.getTool(),
                "message", ev.getMessage(), "data", Jsons.read(ev.getData()), "durationMs", ev.getDurationMs());
    }

    static String truncate(String s, int n) {
        return s == null ? null : (s.length() <= n ? s : s.substring(0, n));
    }
}
