package com.codeatlas.engine.agent;

import com.codeatlas.engine.guard.SecretRedactor;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Shared state for one run: a key-value blackboard every agent can read, per-run memory notes,
 * the budget, the tool registry and the event sink.
 */
public final class AgentContext {

    private final String runId;
    private final String tenantId;
    private final LlmClient llm;
    private final ExecutionBudget budget;
    private final ToolPolicy policy;
    private final Map<String, AgentTool> tools;
    private final ApprovalGate approvals;
    private final RunListener listener;
    private final Map<String, Object> shared;
    private final List<String> memory;
    private final AtomicLong seq;

    public AgentContext(String runId, String tenantId, LlmClient llm, ExecutionBudget budget, ToolPolicy policy,
                        Map<String, AgentTool> tools, ApprovalGate approvals, RunListener listener) {
        this.runId = runId;
        this.tenantId = tenantId;
        this.llm = llm;
        this.budget = budget;
        this.policy = policy;
        this.tools = Map.copyOf(tools);
        this.approvals = approvals;
        this.listener = listener;
        this.shared = new ConcurrentHashMap<>();
        this.memory = Collections.synchronizedList(new ArrayList<>());
        this.seq = new AtomicLong();
    }

    private AgentContext(AgentContext o, LlmClient llm) {
        this.runId = o.runId;
        this.tenantId = o.tenantId;
        this.llm = llm;
        this.budget = o.budget;
        this.policy = o.policy;
        this.tools = o.tools;
        this.approvals = o.approvals;
        this.listener = o.listener;
        this.shared = o.shared;
        this.memory = o.memory;
        this.seq = o.seq;
    }

    /** Same run state, but with the model marked unavailable so agents use their deterministic path. */
    public AgentContext withoutLlm() {
        LlmClient off = new LlmClient() {
            @Override
            public Response chat(Request request) {
                throw new IllegalStateException("LLM disabled for fallback execution");
            }

            @Override
            public boolean available() {
                return false;
            }
        };
        return new AgentContext(this, off);
    }

    public String runId() {
        return runId;
    }

    public String tenantId() {
        return tenantId;
    }

    public LlmClient llm() {
        return llm;
    }

    public ExecutionBudget budget() {
        return budget;
    }

    public Map<String, Object> shared() {
        return shared;
    }

    public List<String> memory() {
        return memory;
    }

    public void remember(String note) {
        memory.add(SecretRedactor.redact(note));
    }

    public void emit(RunEvent.Type type, String agent, String tool, String message, Map<String, Object> data, Long durationMs) {
        Map<String, Object> d = data == null ? Map.of() : new LinkedHashMap<>(data);
        listener.onEvent(new RunEvent(runId, seq.incrementAndGet(), Instant.now(), type, agent, tool,
                SecretRedactor.redact(message), d, durationMs));
    }

    /**
     * Invokes a tool on behalf of an agent, enforcing the allow-list, the budget and human approval for
     * side-effecting tools. Never throws for policy violations: returns a failed result the agent can reason about.
     */
    public AgentTool.Result callTool(String agent, String toolName, Map<String, Object> args) {
        if (!policy.permits(agent, toolName)) {
            emit(RunEvent.Type.TOOL_RESULT, agent, toolName, "Blocked: tool not on allow-list for " + agent, Map.of("blocked", true), 0L);
            return AgentTool.Result.fail("Tool '" + toolName + "' is not permitted for agent " + agent);
        }
        AgentTool tool = tools.get(toolName);
        if (tool == null) return AgentTool.Result.fail("Unknown tool " + toolName);
        budget.toolCall();
        Map<String, Object> safeArgs = args == null ? Map.of() : args;
        emit(RunEvent.Type.TOOL_CALLED, agent, toolName, "Calling " + toolName, Map.of("args", SecretRedactor.redact(String.valueOf(safeArgs))), null);
        if (tool.sideEffecting()) {
            emit(RunEvent.Type.APPROVAL_REQUESTED, agent, toolName, "Approval required for " + toolName, Map.of("args", String.valueOf(safeArgs)), null);
            ApprovalGate.Decision d = approvals.await(runId, agent, toolName, safeArgs);
            emit(RunEvent.Type.APPROVAL_DECIDED, agent, toolName, d.approved() ? "Approved by " + d.decidedBy() : "Rejected: " + d.comment(),
                    Map.of("approved", d.approved()), null);
            if (!d.approved()) return AgentTool.Result.fail("Action rejected by human reviewer: " + d.comment());
        }
        long t0 = System.nanoTime();
        AgentTool.Result r;
        try {
            r = tool.invoke(safeArgs, this);
        } catch (RuntimeException e) {
            r = AgentTool.Result.fail("Tool error: " + e.getMessage());
        }
        long ms = (System.nanoTime() - t0) / 1_000_000;
        emit(RunEvent.Type.TOOL_RESULT, agent, toolName, (r.ok() ? "OK: " : "FAILED: ") + r.summary(), Map.of("ok", r.ok()), ms);
        return r;
    }

    public Map<String, AgentTool> tools() {
        return tools;
    }

    public ToolPolicy policy() {
        return policy;
    }

    public Instant now() {
        return Instant.now();
    }
}
