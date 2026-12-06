package com.codeatlas.agents;

import com.codeatlas.code.CodeIntelService;
import com.codeatlas.code.CodeRepository;
import com.codeatlas.code.CodeRepositoryRepository;
import com.codeatlas.common.Maps;
import com.codeatlas.engine.agent.AgentContext;
import com.codeatlas.engine.agent.AgentTool;
import com.codeatlas.engine.agent.RunEvent;
import com.codeatlas.engine.code.IssueClassifier;
import com.codeatlas.engine.code.SourceAnalyzer;
import com.codeatlas.engine.json.Json;
import com.codeatlas.engine.rag.RetrievalStrategy;
import com.codeatlas.engine.rag.ScoredChunk;
import com.codeatlas.gateway.Caller;
import com.codeatlas.github.GitHubService;
import com.codeatlas.rag.RetrievalService;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiFunction;

/**
 * The tools agents may call. Each tool is tenant-scoped through the run's AgentContext. Only
 * {@code post_issue_comment} and {@code add_issue_labels} have side effects, and both require human approval.
 */
@Component
public class AgentToolbox {

    private final RetrievalService retrieval;
    private final GitHubService github;
    private final CodeIntelService code;
    private final CodeRepositoryRepository repos;

    public AgentToolbox(RetrievalService retrieval, GitHubService github, CodeIntelService code, CodeRepositoryRepository repos) {
        this.retrieval = retrieval;
        this.github = github;
        this.code = code;
        this.repos = repos;
    }

    static Caller caller(AgentContext ctx) {
        return (Caller) ctx.shared().get("caller");
    }

    static UUID tid(AgentContext ctx) {
        return UUID.fromString(ctx.tenantId());
    }

    static boolean demo(AgentContext ctx) {
        return Boolean.TRUE.equals(ctx.shared().get("demo"));
    }

    static String str(Map<String, Object> a, String k, String def) {
        Object v = a.get(k);
        return v == null || v.toString().isBlank() ? def : v.toString();
    }

    static int num(Map<String, Object> a, String k, int def) {
        Object v = a.get(k);
        if (v instanceof Number n) return n.intValue();
        try {
            return v == null ? def : Integer.parseInt(v.toString().replace("#", "").trim());
        } catch (NumberFormatException e) {
            return def;
        }
    }

    static AgentTool tool(String name, String description, String schema, boolean sideEffect,
                          BiFunction<Map<String, Object>, AgentContext, AgentTool.Result> fn) {
        return new AgentTool() {
            public String name() {
                return name;
            }

            public String description() {
                return description;
            }

            public String argsSchema() {
                return schema;
            }

            public boolean sideEffecting() {
                return sideEffect;
            }

            public Result invoke(Map<String, Object> args, AgentContext ctx) {
                return fn.apply(args, ctx);
            }
        };
    }

    public Map<String, AgentTool> all() {
        Map<String, AgentTool> m = new LinkedHashMap<>();
        for (AgentTool t : List.of(searchDocs(), searchCode(), fetchIssue(), listIssues(), classifyIssue(), repoOverview(), scanRepository(),
                readFile(), fetchPullRequest(), generateTestSkeleton(), postIssueComment(), addIssueLabels())) {
            m.put(t.name(), t);
        }
        return m;
    }

    private AgentTool.Result search(Map<String, Object> a, AgentContext ctx, String kind) {
        String q = str(a, "query", str(a, "question", null));
        if (q == null) {
            Object issue = ctx.shared().get("issue");
            if (issue instanceof GitHubService.Issue i) q = i.title() + " " + i.body();
        }
        if (q == null) return AgentTool.Result.fail("query is required");
        RetrievalService.Result r = retrieval.search(caller(ctx), q.length() > 1500 ? q.substring(0, 1500) : q, RetrievalStrategy.HYBRID_RERANK, 5, kind, null);
        List<Map<String, Object>> hits = new ArrayList<>();
        for (ScoredChunk h : r.hits()) {
            hits.add(Maps.of("rank", h.rank(), "title", h.chunk().title(), "section", h.chunk().metadata().get("section"),
                    "chunkId", h.chunk().id(), "text", h.chunk().text().length() > 700 ? h.chunk().text().substring(0, 700) : h.chunk().text()));
        }
        ctx.emit(RunEvent.Type.RETRIEVAL, null, "search_" + kind, hits.size() + " results for \"" + (q.length() > 80 ? q.substring(0, 80) + "..." : q) + "\"",
                Map.of("strategy", r.executed().name(), "titles", hits.stream().map(h -> h.get("title")).toList(), "notes", r.notes()), null);
        return AgentTool.Result.ok(hits.size() + " results (" + r.executed() + ")", hits);
    }

    AgentTool searchDocs() {
        return tool("search_documentation", "Hybrid search over the organisation's indexed documents", "{\"query\":\"string\"}", false,
                (a, ctx) -> search(a, ctx, "doc"));
    }

    AgentTool searchCode() {
        return tool("search_codebase", "Hybrid search over indexed source code", "{\"query\":\"string\"}", false,
                (a, ctx) -> search(a, ctx, "code"));
    }

    AgentTool fetchIssue() {
        return tool("fetch_issue", "Fetch a GitHub issue (title, body, labels)", "{\"repo\":\"owner/name\",\"number\":\"int\"}", false, (a, ctx) -> {
            String repo = str(a, "repo", GitHubService.SAMPLE_REPO);
            int n = num(a, "number", -1);
            if (n < 0) return AgentTool.Result.fail("number is required");
            GitHubService.Issue i = github.issue(tid(ctx), repo, n, demo(ctx));
            ctx.shared().put("issue", i);
            return AgentTool.Result.ok("Issue #" + n + ": " + i.title(), i);
        });
    }

    AgentTool listIssues() {
        return tool("list_open_issues", "List open issues of a repository (for duplicate detection)", "{\"repo\":\"owner/name\"}", false, (a, ctx) -> {
            List<GitHubService.Issue> list = github.issues(tid(ctx), str(a, "repo", GitHubService.SAMPLE_REPO), demo(ctx));
            return AgentTool.Result.ok(list.size() + " open issues", list.stream().map(i -> Map.of("number", i.number(), "title", i.title())).toList());
        });
    }

    AgentTool classifyIssue() {
        return tool("classify_issue", "Deterministic triage: type, severity, labels and duplicate candidates", "{\"repo\":\"owner/name\",\"number\":\"int\"}", false, (a, ctx) -> {
            String repo = str(a, "repo", GitHubService.SAMPLE_REPO);
            GitHubService.Issue issue = ctx.shared().get("issue") instanceof GitHubService.Issue i ? i : github.issue(tid(ctx), repo, num(a, "number", -1), demo(ctx));
            Map<String, String> others = new LinkedHashMap<>();
            for (GitHubService.Issue o : github.issues(tid(ctx), repo, demo(ctx))) {
                if (o.number() != issue.number()) others.put("#" + o.number(), o.title() + " " + o.body());
            }
            IssueClassifier.Triage t = IssueClassifier.classify(issue.title(), issue.body(), others);
            ctx.shared().put("triage", t);
            return AgentTool.Result.ok("type=" + t.type() + " severity=" + t.severity() + " duplicates=" + t.possibleDuplicates().size(), t);
        });
    }

    private CodeRepository repo(Map<String, Object> a, AgentContext ctx) {
        String id = str(a, "repositoryId", null);
        if (id != null) return repos.findByIdAndTenantId(UUID.fromString(id), tid(ctx)).orElseThrow(() -> new IllegalArgumentException("Unknown repository"));
        return repos.findByTenantIdOrderByCreatedAtDesc(tid(ctx)).stream().findFirst().orElseThrow(() -> new IllegalArgumentException("No repository indexed"));
    }

    AgentTool repoOverview() {
        return tool("repo_overview", "Structure, languages, symbols and entry points of an indexed repository", "{\"repositoryId\":\"uuid\"}", false, (a, ctx) -> {
            CodeRepository r = repo(a, ctx);
            Map<String, Object> o = code.overview(tid(ctx), r.getId());
            o.put("fileList", code.files(tid(ctx), r.getId()).stream().map(f -> f.get("path")).limit(80).toList());
            return AgentTool.Result.ok(r.getFullName() + ": " + o.get("files") + " files, " + o.get("symbols") + " symbols", o);
        });
    }

    AgentTool scanRepository() {
        return tool("scan_repository", "Run the static security scanner over every file of a repository", "{\"repositoryId\":\"uuid\"}", false, (a, ctx) -> {
            CodeRepository r = repo(a, ctx);
            Map<String, Object> s = code.scan(tid(ctx), r.getId());
            ctx.shared().put("scan", s);
            return AgentTool.Result.ok("Findings by severity: " + s.get("bySeverity"), s);
        });
    }

    AgentTool readFile() {
        return tool("read_file", "Read an indexed source file with symbols and scanner findings", "{\"fileId\":\"uuid\"} or {\"path\":\"string\",\"repositoryId\":\"uuid\"}", false, (a, ctx) -> {
            String fileId = str(a, "fileId", null);
            if (fileId == null) {
                String path = str(a, "path", null);
                if (path == null) return AgentTool.Result.fail("fileId or path required");
                CodeRepository r = repo(a, ctx);
                fileId = code.files(tid(ctx), r.getId()).stream().filter(f -> path.equals(f.get("path"))).map(f -> f.get("id").toString())
                        .findFirst().orElse(null);
                if (fileId == null) return AgentTool.Result.fail("File not found: " + path);
            }
            Map<String, Object> f = code.file(tid(ctx), UUID.fromString(fileId));
            String content = (String) f.get("content");
            if (content.length() > 8000) f.put("content", content.substring(0, 8000) + "\n...[truncated]");
            return AgentTool.Result.ok("Read " + f.get("path"), f);
        });
    }

    AgentTool fetchPullRequest() {
        return tool("fetch_pull_request", "Fetch the changed files and patches of a pull request", "{\"repo\":\"owner/name\",\"number\":\"int\"}", false, (a, ctx) -> {
            String repo = str(a, "repo", GitHubService.SAMPLE_REPO);
            if (demo(ctx) || GitHubService.SAMPLE_REPO.equals(repo)) {
                try {
                    String diff = new String(new ClassPathResource("demo/sample-pr.diff").getInputStream().readAllBytes(), StandardCharsets.UTF_8);
                    ctx.shared().put("diff", diff);
                    return AgentTool.Result.ok("Sample pull request #7 (synthetic)", Map.of("repo", GitHubService.SAMPLE_REPO, "number", 7, "patch", diff));
                } catch (IOException e) {
                    return AgentTool.Result.fail("Sample diff missing");
                }
            }
            List<Map<String, Object>> files = github.pullFiles(tid(ctx), repo, num(a, "number", -1));
            return AgentTool.Result.ok(files.size() + " changed files", files);
        });
    }

    AgentTool generateTestSkeleton() {
        return tool("generate_test_skeleton", "Generate a unit-test skeleton for a source file (returned as text, never executed)",
                "{\"fileId\":\"uuid\"} or {\"path\":\"string\"}", false, (a, ctx) -> {
                    AgentTool.Result read = readFile().invoke(a, ctx);
                    if (!read.ok()) return read;
                    Map<String, Object> f = Json.obj(read.data());
                    String skeleton = SourceAnalyzer.testSkeleton((String) f.get("path"), (String) f.get("content"));
                    return AgentTool.Result.ok("Skeleton for " + f.get("path"), Map.of("path", f.get("path"), "test", skeleton));
                });
    }

    AgentTool postIssueComment() {
        return tool("post_issue_comment", "Post a comment on a GitHub issue", "{\"repo\":\"owner/name\",\"number\":\"int\",\"body\":\"markdown\"}", true, (a, ctx) -> {
            String body = str(a, "body", null);
            if (body == null) return AgentTool.Result.fail("body is required");
            Map<String, Object> r = github.postComment(tid(ctx), demo(ctx), str(a, "repo", GitHubService.SAMPLE_REPO), num(a, "number", -1),
                    body + "\n\n_Posted by CodeAtlas AI after human approval._");
            return AgentTool.Result.ok(Boolean.TRUE.equals(r.get("simulated")) ? "Comment recorded (demo: not posted to GitHub)" : "Comment posted", r);
        });
    }

    AgentTool addIssueLabels() {
        return tool("add_issue_labels", "Add labels to a GitHub issue", "{\"repo\":\"owner/name\",\"number\":\"int\",\"labels\":[\"string\"]}", true, (a, ctx) -> {
            List<String> labels = Json.arr(a.get("labels")).stream().map(Object::toString).toList();
            String repo = str(a, "repo", GitHubService.SAMPLE_REPO);
            if (demo(ctx) || GitHubService.SAMPLE_REPO.equals(repo)) {
                return AgentTool.Result.ok("Labels recorded (demo: not applied on GitHub)", Map.of("labels", labels, "simulated", true));
            }
            return AgentTool.Result.fail("Label writes are disabled in this build; use post_issue_comment");
        });
    }
}
