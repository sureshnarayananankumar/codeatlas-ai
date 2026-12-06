package com.codeatlas.agents;

import com.codeatlas.common.ApiException;
import com.codeatlas.common.Jsons;
import com.codeatlas.common.Maps;
import com.codeatlas.gateway.Caller;
import com.codeatlas.security.AuthUser;
import com.codeatlas.security.CurrentUser;
import com.codeatlas.security.Role;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Tag(name = "Agent centre")
@RestController
@RequestMapping("/api/agents")
public class AgentController {

    private final AgentRunService service;
    private final AgentRunRepository runs;
    private final AgentRunEventRepository events;
    private final ApprovalRepository approvalRepo;
    private final ApprovalService approvals;
    private final AgentRegistry registry;
    private final RunEventHub hub;

    public AgentController(AgentRunService service, AgentRunRepository runs, AgentRunEventRepository events, ApprovalRepository approvalRepo,
                           ApprovalService approvals, AgentRegistry registry, RunEventHub hub) {
        this.service = service;
        this.runs = runs;
        this.events = events;
        this.approvalRepo = approvalRepo;
        this.approvals = approvals;
        this.registry = registry;
        this.hub = hub;
    }

    public record StartRun(@NotBlank String workflow, Map<String, Object> inputs) {
    }

    public record Decision(boolean approve, @Size(max = 500) String comment) {
    }

    @GetMapping
    public Map<String, Object> catalog() {
        var tools = registry.tools();
        return Maps.of("agents", AgentRegistry.DEFINITIONS.stream().map(d -> Maps.of("name", d.name(), "title", d.title(),
                        "description", d.description(), "tools", d.tools().stream().sorted().toList())).toList(),
                "tools", tools.values().stream().map(t -> Maps.of("name", t.name(), "description", t.description(), "args", t.argsSchema(),
                        "requiresApproval", t.sideEffecting())).toList(),
                "workflows", WorkflowCatalog.WORKFLOWS);
    }

    @PostMapping("/runs")
    public Map<String, Object> start(@Valid @RequestBody StartRun req, @RequestHeader(value = "Idempotency-Key", required = false) String idem) {
        if (!CurrentUser.get().isDemo()) CurrentUser.require(Role.DEVELOPER);
        AgentRun r = service.start(Caller.current("agents"), req.workflow(), req.inputs() == null ? Map.of() : req.inputs(), idem);
        return view(r);
    }

    @GetMapping("/runs")
    public List<Map<String, Object>> list() {
        return runs.findTop100ByTenantIdOrderByStartedAtDesc(CurrentUser.get().tenantId()).stream().map(AgentController::view).toList();
    }

    @GetMapping("/runs/{id}")
    public Map<String, Object> detail(@PathVariable UUID id) {
        AgentRun r = runs.findByIdAndTenantId(id, CurrentUser.get().tenantId()).orElseThrow(() -> ApiException.notFound("Run"));
        Map<String, Object> v = view(r);
        v.put("events", events.findByRunIdOrderBySeqAsc(id).stream().map(AgentRunService::view).toList());
        v.put("approvals", approvalRepo.findByRunIdOrderByCreatedAtAsc(id).stream().map(AgentController::view).toList());
        return v;
    }

    /** Live trace over SSE. Replays stored events first, then streams new ones until the run ends. */
    @GetMapping(value = "/runs/{id}/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@PathVariable UUID id) throws IOException {
        AgentRun r = runs.findByIdAndTenantId(id, CurrentUser.get().tenantId()).orElseThrow(() -> ApiException.notFound("Run"));
        SseEmitter emitter = new SseEmitter(15 * 60_000L);
        boolean active = List.of("RUNNING", "WAITING_APPROVAL").contains(r.getStatus());
        if (active) hub.subscribe(id, emitter);
        for (AgentRunEvent e : events.findByRunIdOrderBySeqAsc(id)) emitter.send(SseEmitter.event().name("event").data(AgentRunService.view(e)));
        if (!active) {
            emitter.send(SseEmitter.event().name("status").data(Maps.of("status", r.getStatus(), "summary", r.getSummary())));
            emitter.send(SseEmitter.event().name("end").data(Map.of("runId", id.toString())));
            emitter.complete();
        }
        return emitter;
    }

    @PostMapping("/runs/{id}/cancel")
    public Map<String, Object> cancel(@PathVariable UUID id) {
        service.cancel(CurrentUser.get().tenantId(), id);
        return Map.of("cancelling", true);
    }

    @GetMapping("/approvals")
    public List<Map<String, Object>> pending(@RequestParam(defaultValue = "PENDING") String status) {
        return approvalRepo.findByTenantIdAndStatusOrderByCreatedAtDesc(CurrentUser.get().tenantId(), status).stream().map(AgentController::view).toList();
    }

    @PostMapping("/approvals/{id}")
    public Map<String, Object> decide(@PathVariable UUID id, @Valid @RequestBody Decision d) {
        AuthUser u = CurrentUser.get();
        // Demo users may approve actions in the demo tenant: those actions are simulated and never reach GitHub.
        if (!u.isDemo()) CurrentUser.require(Role.MAINTAINER);
        return view(approvals.decide(u.tenantId(), id, d.approve(), u.email(), d.comment()));
    }

    static Map<String, Object> view(AgentRun r) {
        return Maps.of("id", r.getId(), "workflow", r.getWorkflow(), "goal", r.getGoal(), "inputs", Jsons.read(r.getInputs()), "status", r.getStatus(),
                "summary", r.getSummary(), "error", r.getError(), "totalTokens", r.getTotalTokens(), "toolCalls", r.getToolCalls(), "steps", r.getSteps(),
                "startedAt", r.getStartedAt(), "finishedAt", r.getFinishedAt(), "durationMs", r.getDurationMs());
    }

    static Map<String, Object> view(Approval a) {
        return Maps.of("id", a.getId(), "runId", a.getRunId(), "agent", a.getAgent(), "action", a.getAction(), "details", Jsons.read(a.getDetails()),
                "status", a.getStatus(), "decidedBy", a.getDecidedBy(), "comment", a.getComment(), "createdAt", a.getCreatedAt(), "decidedAt", a.getDecidedAt());
    }
}
