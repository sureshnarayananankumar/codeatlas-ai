package com.codeatlas.agents;

import com.codeatlas.common.Maps;
import com.codeatlas.engine.agent.Agent;
import com.codeatlas.engine.agent.AgentTool;
import com.codeatlas.engine.agent.ToolCallingAgent;
import com.codeatlas.engine.agent.ToolPolicy;
import com.codeatlas.engine.code.IssueClassifier;
import com.codeatlas.engine.guard.CodeScanner;
import com.codeatlas.engine.json.Json;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The eight agents, their prompts and their tool allow-lists. Each agent also has a deterministic summariser so a
 * workflow still yields grounded, verifiable output when no model is reachable (the supervisor's last fallback).
 */
@Component
public class AgentRegistry {

    public record Definition(String name, String title, String description, Set<String> tools) {
    }

    public static final List<Definition> DEFINITIONS = List.of(
            new Definition("issue_triage", "GitHub Issue Triage Agent", "Classifies issues, finds duplicates and drafts a triage comment.",
                    Set.of("fetch_issue", "list_open_issues", "classify_issue", "search_documentation", "post_issue_comment", "add_issue_labels")),
            new Definition("repository_analysis", "Repository Analysis Agent", "Maps structure, languages, entry points and architecture.",
                    Set.of("repo_overview", "read_file", "search_codebase")),
            new Definition("code_review", "Code Review Agent", "Reviews a pull request diff for correctness, design and maintainability.",
                    Set.of("fetch_pull_request", "read_file", "search_codebase", "search_documentation")),
            new Definition("security_review", "Security Review Agent", "Runs the static scanner and explains exploitable risks with CWE references.",
                    Set.of("scan_repository", "read_file", "fetch_pull_request")),
            new Definition("test_generation", "Test Generation Agent", "Proposes unit tests for risky code paths (returned as text, never executed).",
                    Set.of("read_file", "generate_test_skeleton", "search_codebase", "repo_overview")),
            new Definition("documentation", "Documentation Agent", "Writes developer documentation and summaries grounded in code and docs.",
                    Set.of("repo_overview", "read_file", "search_documentation", "search_codebase")),
            new Definition("rag_knowledge", "RAG Knowledge Agent", "Answers questions from indexed documents with citations.",
                    Set.of("search_documentation", "search_codebase")),
            new Definition("supervisor", "Supervisor Agent", "Plans multi-agent workflows, verifies outputs, retries and falls back. Cannot be scheduled by other agents.",
                    Set.of()));

    private final AgentToolbox toolbox;

    public AgentRegistry(AgentToolbox toolbox) {
        this.toolbox = toolbox;
    }

    public Map<String, AgentTool> tools() {
        return toolbox.all();
    }

    public ToolPolicy policy() {
        Map<String, Set<String>> m = new LinkedHashMap<>();
        for (Definition d : DEFINITIONS) m.put(d.name(), d.tools());
        return new ToolPolicy(m);
    }

    public Map<String, Agent> agents() {
        Map<String, Agent> m = new LinkedHashMap<>();
        m.put("issue_triage", new ToolCallingAgent("issue_triage", "Issue triage",
                "You triage GitHub issues. Fetch the issue, run classify_issue, search documentation for relevant guidance, then summarise: "
                        + "type, severity, suggested labels, possible duplicates and next steps. If the task asks you to post a comment, call "
                        + "post_issue_comment with a concise, polite markdown comment; this requires human approval.",
                List.of("fetch_issue", "classify_issue", "search_documentation"), AgentRegistry::triageSummary, 6));
        m.put("repository_analysis", new ToolCallingAgent("repository_analysis", "Repository analysis",
                "You analyse a code repository. Use repo_overview first, read the most important files, and describe architecture, "
                        + "modules, entry points, dependencies and notable patterns. Cite file paths.",
                List.of("repo_overview"), AgentRegistry::overviewSummary, 6));
        m.put("code_review", new ToolCallingAgent("code_review", "Code review",
                "You are a meticulous senior reviewer. Fetch the pull request, evaluate correctness, error handling, naming, tests and design. "
                        + "Give findings as a list with file and line references and a clear verdict (approve / request changes).",
                List.of("fetch_pull_request"), AgentRegistry::reviewSummary, 5));
        m.put("security_review", new ToolCallingAgent("security_review", "Security review",
                "You are an application security engineer. Run scan_repository (or inspect the pull request), then explain the most severe "
                        + "findings: impact, exploit scenario, CWE, and a concrete fix. Only report findings backed by tool output.",
                List.of("scan_repository"), AgentRegistry::securitySummary, 5));
        m.put("test_generation", new ToolCallingAgent("test_generation", "Test generation",
                "You write high-value unit tests. Identify risky functions (use repo_overview / read_file), then propose JUnit 5 tests "
                        + "with concrete inputs and assertions. Tests are returned as text and are never executed on the server.",
                List.of("repo_overview"), AgentRegistry::testSummary, 6));
        m.put("documentation", new ToolCallingAgent("documentation", "Documentation",
                "You write clear developer documentation in markdown: purpose, architecture, how to run, key modules, and caveats. "
                        + "Ground every statement in tool output.",
                List.of("repo_overview"), AgentRegistry::docSummary, 5));
        m.put("rag_knowledge", new ToolCallingAgent("rag_knowledge", "RAG knowledge",
                "You answer questions using search_documentation. Cite sources by title. If nothing relevant is found, say so.",
                List.of("search_documentation"), AgentRegistry::ragSummary, 4));
        return m;
    }

    // ---- deterministic summarisers (fallback path) ----

    private static Agent.Output out(String summary, Map<String, Object> data, double confidence) {
        return new Agent.Output(summary, data, confidence, 0);
    }

    static Agent.Output triageSummary(Agent.Task t, Map<String, AgentTool.Result> r) {
        AgentTool.Result c = r.get("classify_issue");
        if (c == null || !c.ok()) return out("Triage could not classify the issue: " + (c == null ? "no data" : c.summary()), Map.of(), 0.2);
        IssueClassifier.Triage tr = (IssueClassifier.Triage) c.data();
        AgentTool.Result docs = r.get("search_documentation");
        StringBuilder sb = new StringBuilder("**Type:** ").append(tr.type()).append("  \n**Severity:** ").append(tr.severity())
                .append("  \n**Suggested labels:** ").append(String.join(", ", tr.labels()));
        if (!tr.possibleDuplicates().isEmpty()) sb.append("  \n**Possible duplicates:** ").append(tr.possibleDuplicates());
        if (docs != null && docs.ok()) {
            sb.append("  \n**Relevant docs:** ");
            for (Object h : Json.arr(docs.data()).stream().limit(3).toList()) sb.append(Json.obj(h).get("title")).append("; ");
        }
        sb.append("  \n_Deterministic triage (rule-based classifier)._");
        return out(sb.toString(), Maps.of("type", tr.type(), "severity", tr.severity(), "labels", tr.labels(), "duplicates", tr.possibleDuplicates()), 0.6);
    }

    static Agent.Output overviewSummary(Agent.Task t, Map<String, AgentTool.Result> r) {
        AgentTool.Result o = r.get("repo_overview");
        if (o == null || !o.ok()) return out("Repository overview unavailable", Map.of(), 0.2);
        Map<String, Object> d = Json.obj(o.data());
        return out("Repository **" + d.get("repository") + "**: " + d.get("files") + " files, " + d.get("symbols") + " symbols. Languages (lines): "
                + d.get("languages") + ". Entry points: " + d.get("entryPoints") + ". Top-level layout: " + d.get("topLevel") + ".", d, 0.6);
    }

    static Agent.Output reviewSummary(Agent.Task t, Map<String, AgentTool.Result> r) {
        AgentTool.Result pr = r.get("fetch_pull_request");
        if (pr == null || !pr.ok()) return out("Pull request unavailable", Map.of(), 0.2);
        String patch = String.valueOf(Json.obj(pr.data()).getOrDefault("patch", Json.write(pr.data())));
        List<CodeScanner.Finding> f = CodeScanner.scan("diff.java", patch);
        long added = patch.lines().filter(l -> l.startsWith("+") && !l.startsWith("+++")).count();
        long removed = patch.lines().filter(l -> l.startsWith("-") && !l.startsWith("---")).count();
        return out("Diff: +" + added + " / -" + removed + " lines. Scanner findings in added code: " + f.size()
                + (f.isEmpty() ? "." : " — " + f.stream().map(x -> x.ruleId() + " (line " + x.line() + ")").toList())
                + " Verdict: " + (f.isEmpty() ? "no blocking issues detected by rules" : "request changes"), Maps.of("findings", f), 0.5);
    }

    @SuppressWarnings("unchecked")
    static Agent.Output securitySummary(Agent.Task t, Map<String, AgentTool.Result> r) {
        AgentTool.Result s = r.get("scan_repository");
        if (s == null || !s.ok()) return out("Security scan unavailable", Map.of(), 0.2);
        Map<String, Object> d = Json.obj(s.data());
        List<CodeScanner.Finding> findings = (List<CodeScanner.Finding>) d.get("findings");
        StringBuilder sb = new StringBuilder("Findings by severity: ").append(d.get("bySeverity")).append("\n");
        findings.stream().limit(8).forEach(f -> sb.append("- **").append(f.severity()).append("** ").append(f.cwe()).append(" ")
                .append(f.message()).append(" — `").append(f.file()).append(":").append(f.line()).append("`\n"));
        return out(sb.toString().strip(), Maps.of("bySeverity", d.get("bySeverity"), "top", findings.stream().limit(8).toList()), 0.7);
    }

    static Agent.Output testSummary(Agent.Task t, Map<String, AgentTool.Result> r) {
        AgentTool.Result o = r.get("repo_overview");
        if (o == null || !o.ok()) return out("Could not inspect repository for tests", Map.of(), 0.2);
        Map<String, Object> d = Json.obj(o.data());
        return out("Recommend starting with tests for entry points " + d.get("entryPoints")
                + " and files flagged by the security scanner. Use `generate_test_skeleton` per file for JUnit 5 scaffolds.", d, 0.4);
    }

    static Agent.Output docSummary(Agent.Task t, Map<String, AgentTool.Result> r) {
        Agent.Output o = overviewSummary(t, r);
        return out("# Overview\n\n" + o.summary() + "\n\n## Running locally\nSee the repository README for build commands.", o.data(), 0.4);
    }

    static Agent.Output ragSummary(Agent.Task t, Map<String, AgentTool.Result> r) {
        AgentTool.Result s = r.get("search_documentation");
        if (s == null || !s.ok() || Json.arr(s.data()).isEmpty()) return out("No relevant documents found.", Map.of(), 0.3);
        StringBuilder sb = new StringBuilder("Most relevant passages:\n");
        for (Object h : Json.arr(s.data()).stream().limit(3).toList()) {
            Map<String, Object> m = Json.obj(h);
            String text = String.valueOf(m.get("text"));
            sb.append("- **").append(m.get("title")).append("**: ").append(text.length() > 220 ? text.substring(0, 220) + "..." : text).append("\n");
        }
        return out(sb.toString().strip(), Map.of("results", s.data()), 0.5);
    }

}
