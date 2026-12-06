package com.codeatlas.engine.agent;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Supervisor agent: validates a plan, executes steps in dependency order, verifies every output,
 * retries a failing step once and then falls back to the agent's deterministic path, and enforces the budget.
 * Agents cannot schedule the supervisor (no recursion); delegation depth is checked on every task.
 */
public final class Supervisor {

    public static final String NAME = "supervisor";

    public record StepResult(String stepId, String agent, String status, Agent.Output output, long durationMs, int attempts, String error) {
    }

    public record RunResult(String status, String summary, List<StepResult> steps, long tokens, String error) {
    }

    private final Map<String, Agent> agents;
    private final Predicate<Agent.Output> verifier;

    public Supervisor(Map<String, Agent> agents) {
        this(agents, o -> o != null && o.summary() != null && !o.summary().isBlank());
    }

    public Supervisor(Map<String, Agent> agents, Predicate<Agent.Output> verifier) {
        this.agents = Map.copyOf(agents);
        this.verifier = verifier;
    }

    public void validate(Plan plan, int maxSteps) {
        if (plan.steps().isEmpty()) throw new IllegalArgumentException("Plan has no steps");
        if (plan.steps().size() > maxSteps) throw new IllegalArgumentException("Plan exceeds " + maxSteps + " steps");
        Set<String> seen = new HashSet<>();
        for (Plan.Step s : plan.steps()) {
            if (s.agent().equals(NAME)) throw new IllegalArgumentException("Recursive supervisor step is not allowed");
            if (!agents.containsKey(s.agent())) throw new IllegalArgumentException("Unknown agent in plan: " + s.agent());
            for (String d : s.dependsOn()) {
                if (!seen.contains(d)) throw new IllegalArgumentException("Step " + s.id() + " depends on unknown or later step " + d);
            }
            if (!seen.add(s.id())) throw new IllegalArgumentException("Duplicate step id " + s.id());
        }
    }

    public RunResult execute(Plan plan, AgentContext ctx) {
        long tokens = 0;
        List<StepResult> results = new ArrayList<>();
        ctx.emit(RunEvent.Type.RUN_STARTED, NAME, null, "Workflow " + plan.workflow() + ": " + plan.goal(), Map.of("workflow", plan.workflow()), null);
        try {
            validate(plan, ctx.budget().maxSteps());
            List<Map<String, Object>> stepsView = new ArrayList<>();
            for (Plan.Step s : plan.steps()) stepsView.add(Map.of("id", s.id(), "agent", s.agent(), "instruction", s.instruction(), "dependsOn", s.dependsOn()));
            ctx.emit(RunEvent.Type.PLAN_CREATED, NAME, null, plan.steps().size() + " steps planned", Map.of("steps", stepsView), null);
            Set<String> failed = new HashSet<>();
            for (Plan.Step step : plan.steps()) {
                if (step.dependsOn().stream().anyMatch(failed::contains)) {
                    results.add(new StepResult(step.id(), step.agent(), "SKIPPED", null, 0, 0, "Dependency failed"));
                    failed.add(step.id());
                    continue;
                }
                StepResult r = runStep(step, ctx);
                results.add(r);
                if (r.output() != null) tokens += r.output().tokens();
                if (!r.status().equals("SUCCEEDED")) failed.add(step.id());
            }
            boolean allOk = results.stream().allMatch(r -> r.status().equals("SUCCEEDED"));
            String summary = synthesize(plan, results);
            ctx.emit(allOk ? RunEvent.Type.RUN_COMPLETED : RunEvent.Type.RUN_FAILED, NAME, null,
                    allOk ? "Workflow completed" : "Workflow finished with failures",
                    Map.of("steps", results.size(), "tokens", tokens, "toolCalls", ctx.budget().toolCallsUsed()), null);
            return new RunResult(allOk ? "SUCCEEDED" : "PARTIAL", summary, results, tokens, null);
        } catch (RuntimeException e) {
            ctx.emit(RunEvent.Type.RUN_FAILED, NAME, null, "Run aborted: " + e.getMessage(), null, null);
            return new RunResult("FAILED", "Run aborted: " + e.getMessage(), results, tokens, e.getMessage());
        }
    }

    private StepResult runStep(Plan.Step step, AgentContext ctx) {
        Agent agent = agents.get(step.agent());
        Map<String, Object> inputs = new LinkedHashMap<>(step.inputs());
        for (String d : step.dependsOn()) {
            Object prev = ctx.shared().get("output:" + d);
            if (prev != null) inputs.put("from_" + d, prev);
        }
        Agent.Task task = new Agent.Task(step.instruction(), inputs, 1);
        long t0 = System.nanoTime();
        int attempts = 0;
        String lastError = null;
        for (int attempt = 1; attempt <= 3; attempt++) {
            attempts = attempt;
            AgentContext runCtx = attempt == 3 ? ctx.withoutLlm() : ctx;
            if (attempt == 2) ctx.emit(RunEvent.Type.RETRY, step.agent(), null, "Retrying step " + step.id(), Map.of("reason", String.valueOf(lastError)), null);
            if (attempt == 3) ctx.emit(RunEvent.Type.FALLBACK, step.agent(), null, "Falling back to deterministic execution", null, null);
            ctx.emit(RunEvent.Type.AGENT_STARTED, step.agent(), null, step.instruction(), Map.of("step", step.id(), "attempt", attempt), null);
            try {
                Agent.Output out = agent.run(task, runCtx);
                boolean ok = verifier.test(out);
                ctx.emit(RunEvent.Type.VERIFICATION, NAME, null, ok ? "Output of " + step.id() + " verified" : "Output of " + step.id() + " failed verification",
                        Map.of("passed", ok, "confidence", out == null ? 0 : out.confidence()), null);
                if (ok) {
                    long ms = (System.nanoTime() - t0) / 1_000_000;
                    ctx.shared().put("output:" + step.id(), Map.of("summary", out.summary(), "data", out.data()));
                    ctx.remember(step.agent() + ": " + out.summary());
                    ctx.emit(RunEvent.Type.AGENT_COMPLETED, step.agent(), null, out.summary(), Map.of("step", step.id(), "data", out.data()), ms);
                    return new StepResult(step.id(), step.agent(), "SUCCEEDED", out, ms, attempts, null);
                }
                lastError = "verification failed";
            } catch (ExecutionBudget.BudgetExceededException e) {
                long ms = (System.nanoTime() - t0) / 1_000_000;
                ctx.emit(RunEvent.Type.AGENT_FAILED, step.agent(), null, e.getMessage(), Map.of("step", step.id()), ms);
                throw e;
            } catch (RuntimeException e) {
                lastError = e.getClass().getSimpleName() + ": " + e.getMessage();
            }
        }
        long ms = (System.nanoTime() - t0) / 1_000_000;
        ctx.emit(RunEvent.Type.AGENT_FAILED, step.agent(), null, "Step failed: " + lastError, Map.of("step", step.id()), ms);
        return new StepResult(step.id(), step.agent(), "FAILED", null, ms, attempts, lastError);
    }

    private String synthesize(Plan plan, List<StepResult> results) {
        StringBuilder sb = new StringBuilder("## ").append(plan.goal()).append("\n\n");
        for (StepResult r : results) {
            sb.append("### ").append(r.agent()).append(" — ").append(r.status()).append("\n");
            if (r.output() != null) sb.append(r.output().summary()).append("\n\n");
            else if (r.error() != null) sb.append("_").append(r.error()).append("_\n\n");
        }
        return sb.toString().strip();
    }
}
