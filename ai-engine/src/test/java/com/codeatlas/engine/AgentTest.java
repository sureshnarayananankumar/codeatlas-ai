package com.codeatlas.engine;

import com.codeatlas.engine.agent.Agent;
import com.codeatlas.engine.agent.AgentContext;
import com.codeatlas.engine.agent.AgentTool;
import com.codeatlas.engine.agent.ApprovalGate;
import com.codeatlas.engine.agent.ExecutionBudget;
import com.codeatlas.engine.agent.LlmClient;
import com.codeatlas.engine.agent.Plan;
import com.codeatlas.engine.agent.RunEvent;
import com.codeatlas.engine.agent.Supervisor;
import com.codeatlas.engine.agent.ToolCallingAgent;
import com.codeatlas.engine.agent.ToolPolicy;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AgentTest {

    static final class ScriptedLlm implements LlmClient {
        final Deque<String> replies = new ArrayDeque<>();
        boolean fail;

        ScriptedLlm(String... r) {
            replies.addAll(List.of(r));
        }

        public Response chat(Request request) {
            if (fail) throw new IllegalStateException("provider down");
            String t = replies.isEmpty() ? "{\"action\":\"final\",\"summary\":\"done\"}" : replies.poll();
            return new Response(t, 100, 20, "test", "scripted", 5);
        }
    }

    static AgentTool tool(String name, boolean sideEffect) {
        return new AgentTool() {
            public String name() {
                return name;
            }

            public String description() {
                return name;
            }

            public boolean sideEffecting() {
                return sideEffect;
            }

            public Result invoke(Map<String, Object> args, AgentContext ctx) {
                return Result.ok(name + " ran", Map.of("n", 1));
            }
        };
    }

    static ToolCallingAgent agent(String name, List<String> defaults) {
        return new ToolCallingAgent(name, "test agent", "You are a test agent.", defaults,
                (task, results) -> new Agent.Output("fallback summary of " + results.keySet(), Map.of(), 0.5, 0), 4);
    }

    private final List<RunEvent> events = new CopyOnWriteArrayList<>();

    AgentContext ctx(LlmClient llm, ApprovalGate gate, ExecutionBudget budget) {
        return new AgentContext("run-1", "t1", llm, budget,
                new ToolPolicy(Map.of("reviewer", Set.of("search", "post_comment"), "writer", Set.of("search"))),
                Map.of("search", tool("search", false), "post_comment", tool("post_comment", true), "delete_repo", tool("delete_repo", true)),
                gate, events::add);
    }

    @Test
    void agentCallsToolThenFinishes() {
        ScriptedLlm llm = new ScriptedLlm("{\"action\":\"tool\",\"tool\":\"search\",\"args\":{\"q\":\"x\"}}",
                "```json\n{\"action\":\"final\",\"summary\":\"Found it\",\"data\":{\"k\":1}}\n```");
        Agent.Output out = agent("reviewer", List.of("search")).run(new Agent.Task("find", Map.of(), 1), ctx(llm, ApprovalGate.denyAll(), ExecutionBudget.defaults()));
        assertEquals("Found it", out.summary());
        assertTrue(events.stream().anyMatch(e -> e.type() == RunEvent.Type.TOOL_CALLED && "search".equals(e.tool())));
        assertEquals(240, out.tokens());
    }

    @Test
    void toolOutsideAllowListIsBlocked() {
        ScriptedLlm llm = new ScriptedLlm("{\"action\":\"tool\",\"tool\":\"delete_repo\",\"args\":{}}", "{\"action\":\"final\",\"summary\":\"ok\"}");
        agent("writer", List.of()).run(new Agent.Task("x", Map.of(), 1), ctx(llm, ApprovalGate.denyAll(), ExecutionBudget.defaults()));
        assertTrue(events.stream().anyMatch(e -> e.type() == RunEvent.Type.TOOL_RESULT && e.message().startsWith("Blocked")));
    }

    @Test
    void sideEffectingToolRequiresApproval() {
        ScriptedLlm llm = new ScriptedLlm("{\"action\":\"tool\",\"tool\":\"post_comment\",\"args\":{\"body\":\"hi\"}}", "{\"action\":\"final\",\"summary\":\"ok\"}");
        agent("reviewer", List.of()).run(new Agent.Task("x", Map.of(), 1), ctx(llm, ApprovalGate.denyAll(), ExecutionBudget.defaults()));
        assertTrue(events.stream().anyMatch(e -> e.type() == RunEvent.Type.APPROVAL_REQUESTED));
        assertTrue(events.stream().anyMatch(e -> e.type() == RunEvent.Type.APPROVAL_DECIDED && e.message().startsWith("Rejected")));
        assertFalse(events.stream().anyMatch(e -> e.type() == RunEvent.Type.TOOL_RESULT && e.message().startsWith("OK: post_comment")));

        events.clear();
        ScriptedLlm llm2 = new ScriptedLlm("{\"action\":\"tool\",\"tool\":\"post_comment\",\"args\":{}}", "{\"action\":\"final\",\"summary\":\"ok\"}");
        ApprovalGate approve = (r, a, act, d) -> new ApprovalGate.Decision(true, "alice", "lgtm");
        agent("reviewer", List.of()).run(new Agent.Task("x", Map.of(), 1), ctx(llm2, approve, ExecutionBudget.defaults()));
        assertTrue(events.stream().anyMatch(e -> e.type() == RunEvent.Type.TOOL_RESULT && e.message().startsWith("OK: post_comment")));
    }

    @Test
    void supervisorRetriesThenFallsBackWhenProviderDown() {
        ScriptedLlm llm = new ScriptedLlm();
        llm.fail = true;
        Supervisor sup = new Supervisor(Map.of("reviewer", agent("reviewer", List.of("search"))));
        Plan plan = new Plan("test", "Review", List.of(new Plan.Step("s1", "reviewer", "review", List.of(), Map.of())));
        Supervisor.RunResult res = sup.execute(plan, ctx(llm, ApprovalGate.denyAll(), ExecutionBudget.defaults()));
        assertEquals("SUCCEEDED", res.status());
        assertEquals(3, res.steps().get(0).attempts());
        assertTrue(res.steps().get(0).output().summary().startsWith("fallback summary"));
        assertTrue(events.stream().anyMatch(e -> e.type() == RunEvent.Type.RETRY));
        assertTrue(events.stream().anyMatch(e -> e.type() == RunEvent.Type.FALLBACK));
    }

    @Test
    void supervisorRejectsRecursiveAndUnknownSteps() {
        Supervisor sup = new Supervisor(Map.of("reviewer", agent("reviewer", List.of())));
        assertThrows(IllegalArgumentException.class, () -> sup.validate(new Plan("w", "g",
                List.of(new Plan.Step("s1", "supervisor", "x", List.of(), Map.of()))), 5));
        assertThrows(IllegalArgumentException.class, () -> sup.validate(new Plan("w", "g",
                List.of(new Plan.Step("s1", "ghost", "x", List.of(), Map.of()))), 5));
        assertThrows(IllegalArgumentException.class, () -> sup.validate(new Plan("w", "g",
                List.of(new Plan.Step("s1", "reviewer", "x", List.of("s2"), Map.of()))), 5));
    }

    @Test
    void budgetStopsRunawayAgent() {
        List<String> loop = new ArrayList<>();
        for (int i = 0; i < 50; i++) loop.add("{\"action\":\"tool\",\"tool\":\"search\",\"args\":{}}");
        ScriptedLlm llm = new ScriptedLlm(loop.toArray(new String[0]));
        Supervisor sup = new Supervisor(Map.of("reviewer", new ToolCallingAgent("reviewer", "d", "s", List.of(),
                (t, r) -> new Agent.Output("x", Map.of(), 0.1, 0), 50)));
        Plan plan = new Plan("w", "g", List.of(new Plan.Step("s1", "reviewer", "loop", List.of(), Map.of())));
        Supervisor.RunResult res = sup.execute(plan, ctx(llm, ApprovalGate.denyAll(), new ExecutionBudget(5, 3, 2, 100_000, Duration.ofMinutes(1))));
        assertEquals("FAILED", res.status());
        assertTrue(res.error().contains("budget"));
    }

    @Test
    void dependentStepIsSkippedWhenUpstreamFails() {
        Agent broken = new Agent() {
            public String name() {
                return "writer";
            }

            public String description() {
                return "";
            }

            public Output run(Task task, AgentContext ctx) {
                throw new IllegalStateException("boom");
            }
        };
        Supervisor sup = new Supervisor(Map.of("writer", broken, "reviewer", agent("reviewer", List.of())));
        Plan plan = new Plan("w", "g", List.of(new Plan.Step("a", "writer", "x", List.of(), Map.of()),
                new Plan.Step("b", "reviewer", "y", List.of("a"), Map.of())));
        Supervisor.RunResult res = sup.execute(plan, ctx(new ScriptedLlm(), ApprovalGate.denyAll(), ExecutionBudget.defaults()));
        assertEquals("PARTIAL", res.status());
        assertEquals("FAILED", res.steps().get(0).status());
        assertEquals("SKIPPED", res.steps().get(1).status());
    }
}
