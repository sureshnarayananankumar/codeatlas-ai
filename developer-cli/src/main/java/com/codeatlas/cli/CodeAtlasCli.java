package com.codeatlas.cli;

import com.codeatlas.engine.json.Json;

import java.io.BufferedReader;
import java.io.Console;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * {@code codeatlas} — developer CLI for CodeAtlas AI.
 *
 * <pre>
 * codeatlas init [--api-url URL] [--token TOKEN]
 * codeatlas index &lt;path | owner/repo&gt; [--ref BRANCH]
 * codeatlas search "&lt;query&gt;" [--code] [--strategy BM25|VECTOR|HYBRID|HYBRID_RERANK] [-k N]
 * codeatlas explain &lt;file&gt; [--question "..."]
 * codeatlas review [--diff FILE | --staged]
 * codeatlas test &lt;file&gt;
 * codeatlas agent run &lt;workflow&gt; [--input key=value ...] [--no-watch]
 * </pre>
 */
public final class CodeAtlasCli {

    private final PrintStream out;
    private final PrintStream err;
    private final Path configPath;

    public CodeAtlasCli(PrintStream out, PrintStream err, Path configPath) {
        this.out = out;
        this.err = err;
        this.configPath = configPath;
    }

    public static void main(String[] args) {
        int code = new CodeAtlasCli(System.out, System.err, Config.defaultPath()).run(args);
        System.exit(code);
    }

    public int run(String[] args) {
        if (args.length == 0 || args[0].equals("--help") || args[0].equals("-h") || args[0].equals("help")) {
            usage();
            return args.length == 0 ? 1 : 0;
        }
        try {
            return switch (args[0]) {
                case "init" -> init(args);
                case "index" -> index(args);
                case "search" -> search(args);
                case "explain" -> explain(args);
                case "review" -> review(args);
                case "test" -> test(args);
                case "agent" -> agent(args);
                case "version", "--version" -> {
                    out.println("codeatlas 1.0.0");
                    yield 0;
                }
                default -> {
                    err.println("Unknown command: " + args[0]);
                    usage();
                    yield 1;
                }
            };
        } catch (ApiClient.ApiError e) {
            err.println("error: " + e.getMessage());
            if (e.status == 401) err.println("hint: create a token in CodeAtlas (Settings > API tokens) and run `codeatlas init`");
            return 2;
        } catch (IOException | IllegalStateException | IllegalArgumentException e) {
            err.println("error: " + e.getMessage());
            return 2;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return 130;
        }
    }

    void usage() {
        out.println("""
                CodeAtlas AI developer CLI

                Usage:
                  codeatlas init [--api-url URL] [--token TOKEN]     Save API URL and personal access token
                  codeatlas index <path|owner/repo> [--ref BRANCH]   Index a local project or a public GitHub repository
                  codeatlas search "<query>" [--code] [--strategy S] [-k N]
                  codeatlas explain <file> [--question "..."]        Explain a local source file
                  codeatlas review [--diff FILE | --staged]          Review a diff (default: git diff HEAD)
                  codeatlas test <file>                              Generate unit tests for a local file
                  codeatlas agent run <workflow> [--input k=v ...] [--no-watch]
                  codeatlas version

                Environment: CODEATLAS_API_URL, CODEATLAS_TOKEN, CODEATLAS_CONFIG""");
    }

    static String opt(String[] args, String name, String def) {
        for (int i = 0; i < args.length - 1; i++) if (args[i].equals(name)) return args[i + 1];
        return def;
    }

    static boolean flag(String[] args, String name) {
        for (String a : args) if (a.equals(name)) return true;
        return false;
    }

    /** First positional argument after the command, skipping options and their values. */
    static String positional(String[] args, int from) {
        Set<String> withValue = Set.of("--api-url", "--token", "--ref", "--strategy", "-k", "--question", "--diff", "--input");
        for (int i = from; i < args.length; i++) {
            if (withValue.contains(args[i])) {
                i++;
                continue;
            }
            if (!args[i].startsWith("--")) return args[i];
        }
        return null;
    }

    ApiClient client() throws IOException {
        Config c = Config.load(configPath);
        if (c.token() == null || c.token().isBlank()) throw new IllegalStateException("No API token configured. Run: codeatlas init");
        return new ApiClient(c);
    }

    int init(String[] args) throws IOException, InterruptedException {
        Config existing = Config.load(configPath);
        String url = opt(args, "--api-url", null);
        String token = opt(args, "--token", null);
        Console console = System.console();
        if (url == null) url = prompt(console, "API URL", existing.apiUrl() == null ? "http://localhost:8080" : existing.apiUrl());
        if (token == null) {
            if (console != null) {
                char[] t = console.readPassword("Personal access token (input hidden): ");
                token = t == null ? "" : new String(t);
            } else {
                token = existing.token();
            }
        }
        if (token != null && !token.isBlank() && !token.startsWith("ca_")) throw new IllegalArgumentException("Tokens start with ca_ (create one under Settings > API tokens)");
        Config c = new Config(url, token);
        c.save(configPath);
        out.println("Saved configuration to " + configPath);
        if (token != null && !token.isBlank()) {
            Map<String, Object> me = Json.obj(new ApiClient(c).get("/api/auth/me"));
            out.println("Authenticated as " + me.get("email") + " (" + me.get("role") + ", " + me.get("organization") + ")");
        }
        return 0;
    }

    private String prompt(Console console, String label, String def) throws IOException {
        out.print(label + " [" + def + "]: ");
        out.flush();
        String line = console != null ? console.readLine() : new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8)).readLine();
        return line == null || line.isBlank() ? def : line.trim();
    }

    int index(String[] args) throws IOException, InterruptedException {
        String target = positional(args, 1);
        if (target == null) throw new IllegalArgumentException("usage: codeatlas index <path|owner/repo>");
        ApiClient api = client();
        Path p = Path.of(target);
        Map<String, Object> r;
        if (Files.isDirectory(p)) {
            Zipper.Result z = Zipper.zip(p.toAbsolutePath().normalize(), 150);
            if (z.files() == 0) throw new IllegalArgumentException("No indexable files under " + p);
            out.println("Uploading " + z.files() + " files (" + z.bytes() / 1024 + " KB)...");
            String name = p.toAbsolutePath().normalize().getFileName() + ".zip";
            r = Json.obj(api.upload("/api/code/repos/upload", name, z.zip()));
        } else if (target.matches("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+")) {
            out.println("Indexing GitHub repository " + target + " (read-only)...");
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("fullName", target);
            body.put("ref", opt(args, "--ref", null));
            r = Json.obj(api.post("/api/code/repos", body));
        } else {
            throw new IllegalArgumentException(target + " is neither a directory nor owner/repo");
        }
        out.println("Indexed " + r.get("fullName") + ": " + r.get("fileCount") + " files, status " + r.get("status") + " (id " + r.get("id") + ")");
        return 0;
    }

    int search(String[] args) throws IOException, InterruptedException {
        String q = positional(args, 1);
        if (q == null) throw new IllegalArgumentException("usage: codeatlas search \"<query>\"");
        boolean code = flag(args, "--code");
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("query", q);
        body.put("strategy", opt(args, "--strategy", "HYBRID_RERANK"));
        body.put("k", Integer.parseInt(opt(args, "-k", "5")));
        Map<String, Object> r = Json.obj(client().post(code ? "/api/code/search" : "/api/rag/search", body));
        out.println("Strategy: " + r.get("executed") + "  " + r.get("stageMillis"));
        for (Object n : Json.arr(r.get("notes"))) out.println("  note: " + n);
        for (Object h : Json.arr(r.get("hits"))) {
            Map<String, Object> m = Json.obj(h);
            String text = String.valueOf(m.get("text")).replaceAll("\\s+", " ");
            out.printf("%n[%s] %s  (score %s)%n    %s%n", m.get("rank"), m.get("title"), m.get("score"), text.length() > 220 ? text.substring(0, 220) + "..." : text);
        }
        return 0;
    }

    int explain(String[] args) throws IOException, InterruptedException {
        String file = positional(args, 1);
        if (file == null) throw new IllegalArgumentException("usage: codeatlas explain <file>");
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("snippet", Files.readString(Path.of(file), StandardCharsets.UTF_8));
        body.put("question", opt(args, "--question", null));
        Map<String, Object> r = Json.obj(client().post("/api/code/explain", body));
        out.println(r.get("explanation"));
        out.println("\n-- " + Json.obj(r.get("usage")).get("provider") + "/" + Json.obj(r.get("usage")).get("model"));
        return 0;
    }

    int review(String[] args) throws IOException, InterruptedException {
        String diff;
        String diffFile = opt(args, "--diff", null);
        if (diffFile != null) diff = Files.readString(Path.of(diffFile), StandardCharsets.UTF_8);
        else diff = git(flag(args, "--staged") ? List.of("git", "diff", "--staged") : List.of("git", "diff", "HEAD"));
        if (diff.isBlank()) {
            out.println("No changes to review.");
            return 0;
        }
        Map<String, Object> r = Json.obj(client().post("/api/mcp/tools/review_pull_request", Map.of("diff", diff)));
        List<Object> findings = Json.arr(r.get("staticFindings"));
        out.println("Static findings: " + findings.size());
        for (Object f : findings) {
            Map<String, Object> m = Json.obj(f);
            out.println("  [" + m.get("severity") + "] " + m.get("cwe") + " " + m.get("message") + " (diff line " + m.get("line") + ")");
        }
        if (r.get("review") != null) out.println("\n" + r.get("review"));
        return findings.stream().anyMatch(f -> List.of("HIGH", "CRITICAL").contains(String.valueOf(Json.obj(f).get("severity")))) ? 3 : 0;
    }

    String git(List<String> cmd) throws IOException, InterruptedException {
        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        String output = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        if (p.waitFor() != 0) throw new IOException("git failed: " + output.strip());
        return output;
    }

    int test(String[] args) throws IOException, InterruptedException {
        String file = positional(args, 1);
        if (file == null) throw new IllegalArgumentException("usage: codeatlas test <file>");
        Path p = Path.of(file);
        Map<String, Object> r = Json.obj(client().post("/api/mcp/tools/generate_test_cases",
                Map.of("path", p.getFileName().toString(), "content", Files.readString(p, StandardCharsets.UTF_8))));
        out.println(r.get("tests") != null ? r.get("tests") : r.get("skeleton"));
        return 0;
    }

    int agent(String[] args) throws IOException, InterruptedException {
        if (args.length < 3 || !args[1].equals("run")) throw new IllegalArgumentException("usage: codeatlas agent run <workflow> [--input key=value]");
        String workflow = args[2];
        Map<String, Object> inputs = new LinkedHashMap<>();
        for (int i = 3; i < args.length - 1; i++) {
            if (args[i].equals("--input")) {
                String[] kv = args[i + 1].split("=", 2);
                if (kv.length != 2) throw new IllegalArgumentException("--input expects key=value");
                inputs.put(kv[0], kv[1].matches("\\d+") ? (Object) Long.parseLong(kv[1]) : kv[1]);
            }
        }
        ApiClient api = client();
        Map<String, Object> run = Json.obj(api.post("/api/agents/runs", Map.of("workflow", workflow, "inputs", inputs), UUID.randomUUID().toString()));
        String id = String.valueOf(run.get("id"));
        out.println("Started run " + id + " (" + run.get("goal") + ")");
        if (flag(args, "--no-watch")) return 0;
        Set<Long> seen = new HashSet<>();
        String status = "RUNNING";
        while (status.equals("RUNNING") || status.equals("WAITING_APPROVAL")) {
            Thread.sleep(1500);
            Map<String, Object> d = Json.obj(api.get("/api/agents/runs/" + id));
            status = String.valueOf(d.get("status"));
            for (Object e : Json.arr(d.get("events"))) {
                Map<String, Object> ev = Json.obj(e);
                long seq = ((Number) ev.get("seq")).longValue();
                if (seen.add(seq)) out.println(formatEvent(ev));
            }
            if (status.equals("WAITING_APPROVAL")) out.println("  ... waiting for approval in the CodeAtlas Agent Centre");
        }
        Map<String, Object> d = Json.obj(api.get("/api/agents/runs/" + id));
        out.println("\nStatus: " + status + "  tokens=" + d.get("totalTokens") + " tools=" + d.get("toolCalls") + " duration=" + d.get("durationMs") + "ms\n");
        out.println(d.get("summary"));
        return status.equals("SUCCEEDED") ? 0 : 4;
    }

    static String formatEvent(Map<String, Object> ev) {
        List<String> parts = new ArrayList<>();
        parts.add(String.format("%-18s", ev.get("type")));
        if (ev.get("agent") != null) parts.add(String.valueOf(ev.get("agent")));
        if (ev.get("tool") != null) parts.add("[" + ev.get("tool") + "]");
        String msg = String.valueOf(ev.get("message"));
        parts.add(msg.length() > 140 ? msg.substring(0, 140) + "..." : msg);
        if (ev.get("durationMs") != null) parts.add("(" + ev.get("durationMs") + " ms)");
        return "  " + String.join(" ", parts);
    }
}
