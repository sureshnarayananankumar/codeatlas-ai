package com.codeatlas.cli;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Runs the CLI against a local fake CodeAtlas API. */
class CliTest {

    record Env(HttpServer server, List<String> requests, Path config) {
        String url() {
            return "http://127.0.0.1:" + server.getAddress().getPort();
        }
    }

    static Env fakeApi() throws Exception {
        HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        List<String> reqs = new ArrayList<>();
        AtomicInteger polls = new AtomicInteger();
        s.createContext("/", ex -> {
            String path = ex.getRequestURI().getPath();
            String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            synchronized (reqs) {
                reqs.add(ex.getRequestMethod() + " " + path + " auth=" + ex.getRequestHeaders().getFirst("Authorization") + " " + (body.length() > 200 ? body.substring(0, 200) : body));
            }
            String resp;
            int status = 200;
            switch (path) {
                case "/api/auth/me" -> resp = "{\"email\":\"dev@x.dev\",\"role\":\"DEVELOPER\",\"organization\":\"Acme\"}";
                case "/api/rag/search" -> resp = "{\"executed\":\"HYBRID_RERANK\",\"stageMillis\":{\"total\":12.5},\"notes\":[],\"hits\":[{\"rank\":1,\"title\":\"Rate limits\",\"score\":0.91,\"text\":\"60 requests per minute\"}]}";
                case "/api/code/repos/upload" -> resp = "{\"id\":\"r1\",\"fullName\":\"upload/proj\",\"fileCount\":2,\"status\":\"READY\"}";
                case "/api/mcp/tools/review_pull_request" -> resp = "{\"staticFindings\":[{\"severity\":\"HIGH\",\"cwe\":\"CWE-89\",\"message\":\"SQL concat\",\"line\":3}],\"review\":\"Request changes\"}";
                case "/api/agents/runs" -> resp = "{\"id\":\"run-1\",\"goal\":\"Security review\",\"status\":\"RUNNING\"}";
                case "/api/agents/runs/run-1" -> {
                    boolean done = polls.incrementAndGet() >= 2;
                    resp = "{\"status\":\"" + (done ? "SUCCEEDED" : "RUNNING") + "\",\"summary\":\"All good\",\"totalTokens\":10,\"toolCalls\":1,\"durationMs\":42,"
                            + "\"events\":[{\"seq\":1,\"type\":\"RUN_STARTED\",\"agent\":\"supervisor\",\"message\":\"go\"},{\"seq\":2,\"type\":\"TOOL_CALLED\",\"agent\":\"security_review\",\"tool\":\"scan_repository\",\"message\":\"Calling\"}]}";
                }
                default -> {
                    status = 404;
                    resp = "{\"detail\":\"not found\"}";
                }
            }
            byte[] b = resp.getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(status, b.length);
            try (OutputStream os = ex.getResponseBody()) {
                os.write(b);
            }
        });
        s.start();
        Path cfg = Files.createTempDirectory("codeatlas-cli").resolve("config.json");
        return new Env(s, reqs, cfg);
    }

    static String[] run(Env env, int expectedCode, String... args) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        int code = new CodeAtlasCli(new PrintStream(out, true, StandardCharsets.UTF_8), new PrintStream(err, true, StandardCharsets.UTF_8), env.config()).run(args);
        String o = out.toString(StandardCharsets.UTF_8);
        String e = err.toString(StandardCharsets.UTF_8);
        assertEquals(expectedCode, code, "exit code; stdout=" + o + " stderr=" + e);
        return new String[]{o, e};
    }

    @Test
    void initSavesConfigAndVerifiesToken() throws Exception {
        Env env = fakeApi();
        try {
            String[] r = run(env, 0, "init", "--api-url", env.url(), "--token", "ca_abc123");
            assertTrue(r[0].contains("Authenticated as dev@x.dev"));
            assertTrue(Files.readString(env.config()).contains("ca_abc123"));
            run(env, 2, "init", "--api-url", env.url(), "--token", "not-a-token");
        } finally {
            env.server().stop(0);
        }
    }

    @Test
    void searchPrintsRankedHits() throws Exception {
        Env env = fakeApi();
        try {
            new Config(env.url(), "ca_t").save(env.config());
            String[] r = run(env, 0, "search", "rate limit", "-k", "3");
            assertTrue(r[0].contains("[1] Rate limits"));
            assertTrue(env.requests().stream().anyMatch(x -> x.contains("POST /api/rag/search auth=Bearer ca_t") && x.contains("\"k\":3")));
        } finally {
            env.server().stop(0);
        }
    }

    @Test
    void reviewExitsNonZeroOnHighSeverity() throws Exception {
        Env env = fakeApi();
        try {
            new Config(env.url(), "ca_t").save(env.config());
            Path diff = Files.createTempFile("change", ".diff");
            Files.writeString(diff, "+ String q = \"select * from t where id=\" + id;\n");
            String[] r = run(env, 3, "review", "--diff", diff.toString());
            assertTrue(r[0].contains("CWE-89"));
        } finally {
            env.server().stop(0);
        }
    }

    @Test
    void indexZipsOnlySourceFilesAndSkipsSecrets() throws Exception {
        Env env = fakeApi();
        try {
            new Config(env.url(), "ca_t").save(env.config());
            Path proj = Files.createTempDirectory("proj");
            Files.writeString(proj.resolve("App.java"), "class App {}");
            Files.writeString(proj.resolve(".env"), "SECRET=1");
            Files.createDirectories(proj.resolve("node_modules/x"));
            Files.writeString(proj.resolve("node_modules/x/index.js"), "x");
            Files.writeString(proj.resolve("README.md"), "# hi");
            Zipper.Result z = Zipper.zip(proj, 150);
            assertEquals(2, z.files());
            String[] r = run(env, 0, "index", proj.toString());
            assertTrue(r[0].contains("Indexed upload/proj"));
        } finally {
            env.server().stop(0);
        }
    }

    @Test
    void agentRunStreamsEventsUntilDone() throws Exception {
        Env env = fakeApi();
        try {
            new Config(env.url(), "ca_t").save(env.config());
            String[] r = run(env, 0, "agent", "run", "security-review", "--input", "number=3");
            assertTrue(r[0].contains("TOOL_CALLED"));
            assertTrue(r[0].contains("Status: SUCCEEDED"));
            assertEquals(1, r[0].split("scan_repository", -1).length - 1, "events must not be printed twice");
            assertTrue(env.requests().stream().anyMatch(x -> x.contains("\"number\":3")));
        } finally {
            env.server().stop(0);
        }
    }

    @Test
    void missingTokenGivesHelpfulError() throws Exception {
        Env env = fakeApi();
        try {
            new Config(env.url(), null).save(env.config());
            String[] r = run(env, 2, "search", "x");
            assertTrue(r[1].contains("codeatlas init"));
            assertFalse(r[0].contains("Strategy"));
            run(env, 1, "frobnicate");
        } finally {
            env.server().stop(0);
        }
    }
}
