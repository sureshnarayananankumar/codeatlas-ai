package com.codeatlas.agents;

import com.codeatlas.common.ApiException;
import com.codeatlas.common.Maps;
import com.codeatlas.engine.agent.Plan;
import com.codeatlas.github.GitHubService;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Workflow templates the supervisor executes. Plans are built from templates (not free-form model output) so every
 * step uses a known agent, dependencies are explicit and the step count is bounded.
 */
public final class WorkflowCatalog {

    private WorkflowCatalog() {
    }

    public record Workflow(String id, String title, String description, List<String> requiredInputs, List<String> agents) {
    }

    public static final List<Workflow> WORKFLOWS = List.of(
            new Workflow("issue-triage", "GitHub issue triage", "Classify an issue, find duplicates and related docs, then propose a triage comment (posting needs approval).",
                    List.of("number"), List.of("issue_triage", "rag_knowledge", "issue_triage")),
            new Workflow("repo-analysis", "Repository analysis", "Architecture overview, security scan and a documentation summary for an indexed repository.",
                    List.of(), List.of("repository_analysis", "security_review", "documentation")),
            new Workflow("pr-review", "Pull request review", "Code review, security review and suggested tests for a pull request.",
                    List.of("number"), List.of("code_review", "security_review", "test_generation")),
            new Workflow("security-review", "Security review", "Static scan with explained, prioritised findings.", List.of(), List.of("security_review")),
            new Workflow("test-generation", "Test generation", "Propose unit tests for the riskiest code.", List.of(), List.of("test_generation")),
            new Workflow("documentation", "Documentation", "Generate developer documentation from code and docs.", List.of(), List.of("documentation")),
            new Workflow("knowledge-question", "Knowledge question", "Answer a question from indexed documents with sources.",
                    List.of("question"), List.of("rag_knowledge")),
            new Workflow("full-review", "Full multi-agent review", "Supervisor-orchestrated: analysis, code review, security, tests and docs.",
                    List.of(), List.of("repository_analysis", "code_review", "security_review", "test_generation", "documentation")));

    public static Workflow get(String id) {
        return WORKFLOWS.stream().filter(w -> w.id().equals(id)).findFirst().orElseThrow(() -> ApiException.badRequest("Unknown workflow " + id));
    }

    public static Plan plan(String workflow, Map<String, Object> rawInputs) {
        Workflow w = get(workflow);
        Map<String, Object> in = new LinkedHashMap<>(rawInputs == null ? Map.of() : rawInputs);
        for (String req : w.requiredInputs()) {
            if (in.get(req) == null || in.get(req).toString().isBlank()) throw ApiException.badRequest("Input '" + req + "' is required for " + workflow);
        }
        in.putIfAbsent("repo", GitHubService.SAMPLE_REPO);
        List<Plan.Step> steps = new ArrayList<>();
        switch (workflow) {
            case "issue-triage" -> {
                steps.add(step("triage", "issue_triage", "Fetch issue #" + in.get("number") + " in " + in.get("repo")
                        + ", classify it and identify duplicates. Do not post anything in this step.", List.of(), in));
                steps.add(step("knowledge", "rag_knowledge", "Find internal documentation relevant to resolving this issue.", List.of("triage"),
                        Maps.of("question", "How should we handle: " + in.getOrDefault("title", "issue #" + in.get("number")))));
                steps.add(step("comment", "issue_triage", "Write a short triage comment (type, severity, labels, duplicates, relevant docs) "
                        + "and post it with post_issue_comment to " + in.get("repo") + " issue " + in.get("number") + ". This requires human approval.",
                        List.of("triage", "knowledge"), in));
            }
            case "repo-analysis" -> {
                steps.add(step("analysis", "repository_analysis", "Describe the architecture of the repository.", List.of(), in));
                steps.add(step("security", "security_review", "Scan the repository and explain the top risks.", List.of("analysis"), in));
                steps.add(step("docs", "documentation", "Write a concise README-style overview for new contributors.", List.of("analysis", "security"), in));
            }
            case "pr-review" -> {
                steps.add(step("review", "code_review", "Review pull request #" + in.get("number") + " in " + in.get("repo") + ".", List.of(), in));
                steps.add(step("security", "security_review", "Check the pull request diff for security issues using fetch_pull_request.", List.of("review"), in));
                steps.add(step("tests", "test_generation", "Propose unit tests covering the changed behaviour.", List.of("review"), in));
            }
            case "security-review" -> steps.add(step("security", "security_review", "Run a security review of the repository.", List.of(), in));
            case "test-generation" -> steps.add(step("tests", "test_generation", "Propose unit tests for the riskiest functions.", List.of(), in));
            case "documentation" -> steps.add(step("docs", "documentation", "Generate developer documentation.", List.of(), in));
            case "knowledge-question" -> steps.add(step("answer", "rag_knowledge", "Answer: " + in.get("question"), List.of(), in));
            case "full-review" -> {
                steps.add(step("analysis", "repository_analysis", "Describe the architecture.", List.of(), in));
                steps.add(step("review", "code_review", "Review the sample pull request.", List.of("analysis"), in));
                steps.add(step("security", "security_review", "Scan for security issues.", List.of("analysis"), in));
                steps.add(step("tests", "test_generation", "Propose tests for risky code.", List.of("security"), in));
                steps.add(step("docs", "documentation", "Summarise findings for maintainers.", List.of("review", "security", "tests"), in));
            }
            default -> throw ApiException.badRequest("Unknown workflow " + workflow);
        }
        return new Plan(workflow, w.title(), steps);
    }

    private static Plan.Step step(String id, String agent, String instruction, List<String> deps, Map<String, Object> inputs) {
        return new Plan.Step(id, agent, instruction, deps, inputs);
    }
}
