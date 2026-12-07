package com.codeatlas.admin;

import com.codeatlas.auth.User;
import com.codeatlas.auth.UserRepository;
import com.codeatlas.code.CodeIntelService;
import com.codeatlas.code.CodeRepositoryRepository;
import com.codeatlas.config.AppProperties;
import com.codeatlas.documents.DocumentService;
import com.codeatlas.engine.json.Json;
import com.codeatlas.gateway.Caller;
import com.codeatlas.github.GitHubService;
import com.codeatlas.github.SampleIssue;
import com.codeatlas.github.SampleIssueRepository;
import com.codeatlas.mcp.McpService;
import com.codeatlas.security.Role;
import com.codeatlas.tenant.Organization;
import com.codeatlas.tenant.OrganizationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Seeds the public demo organisation with synthetic data only: the benchmark handbook corpus, a small sample service
 * repository with intentional flaws, and synthetic issues. Users are created only when their passwords are supplied
 * through environment variables, so no credential is ever hard-coded. Idempotent.
 */
@Component
public class DemoDataSeeder {

    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);
    public static final String DEMO_SLUG = "codeatlas-demo";

    private final AppProperties props;
    private final OrganizationRepository orgs;
    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final DocumentService documents;
    private final CodeIntelService code;
    private final CodeRepositoryRepository repos;
    private final SampleIssueRepository issues;
    private final McpService mcp;

    public DemoDataSeeder(AppProperties props, OrganizationRepository orgs, UserRepository users, PasswordEncoder encoder, DocumentService documents,
                          CodeIntelService code, CodeRepositoryRepository repos, SampleIssueRepository issues, McpService mcp) {
        this.props = props;
        this.orgs = orgs;
        this.users = users;
        this.encoder = encoder;
        this.documents = documents;
        this.code = code;
        this.repos = repos;
        this.issues = issues;
        this.mcp = mcp;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onReady() {
        if (!props.demo().enabled()) return;
        Thread.ofVirtual().name("demo-seeder").start(() -> {
            try {
                seed();
            } catch (RuntimeException | IOException e) {
                log.error("Demo seeding failed", e);
            }
        });
    }

    void seed() throws IOException {
        Organization org = orgs.findBySlug(DEMO_SLUG).orElseGet(() -> orgs.save(Organization.create().setName("CodeAtlas Demo").setSlug(DEMO_SLUG)
                .setDemo(true).setMonthlyTokenBudget(3_000_000L)));
        User seedUser = null;
        AppProperties.Demo d = props.demo();
        if (d.adminPassword() != null && d.adminPassword().length() >= 12) seedUser = ensureUser(org, d.adminEmail(), "Demo Administrator", d.adminPassword(), Role.ADMIN);
        // The demo user always exists so the one-click demo works. Without DEMO_PASSWORD it gets a random
        // password that is never logged or shown, so it can only be reached through POST /api/auth/demo.
        boolean demoPasswordSet = d.demoPassword() != null && d.demoPassword().length() >= 8;
        User demo = demoPasswordSet
                ? ensureUser(org, d.demoEmail(), "Demo User", d.demoPassword(), Role.DEMO)
                : users.findByEmailIgnoreCase(d.demoEmail()).orElseGet(() -> ensureUser(org, d.demoEmail(), "Demo User",
                        randomPassword(), Role.DEMO));
        if (seedUser == null) seedUser = demo;
        Caller caller = new Caller(org.getId(), seedUser.getId(), false, "seed");
        mcp.ensureBuiltin(org.getId(), System.getenv().getOrDefault("MCP_PUBLIC_URL", null));
        seedIssues(org);
        seedCorpus(caller);
        if (repos.findByTenantIdAndFullName(org.getId(), GitHubService.SAMPLE_REPO).isEmpty()) {
            Map<String, String> files = new LinkedHashMap<>();
            String root = "demo/sample-repo/";
            for (Resource r : new PathMatchingResourcePatternResolver().getResources("classpath:" + root + "**/*.*")) {
                String url = r.getURL().toString();
                String rel = url.substring(url.indexOf(root) + root.length());
                files.put(rel, new String(r.getInputStream().readAllBytes(), StandardCharsets.UTF_8));
            }
            if (!files.isEmpty()) code.importFiles(caller, GitHubService.SAMPLE_REPO, "sample", files);
        }
        log.info("Demo organisation ready ({})", org.getId());
    }

    /** 48 random bytes, base64url: high entropy and within bcrypt's 72-byte input limit. */
    static String randomPassword() {
        byte[] b = new byte[48];
        new java.security.SecureRandom().nextBytes(b);
        return java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    private User ensureUser(Organization org, String email, String name, String password, Role role) {
        return users.findByEmailIgnoreCase(email).map(u -> {
            if (!encoder.matches(password, u.getPasswordHash())) users.save(u.setPasswordHash(encoder.encode(password)));
            return u;
        }).orElseGet(() -> users.save(User.create().setTenantId(org.getId()).setEmail(email.toLowerCase()).setDisplayName(name)
                .setPasswordHash(encoder.encode(password)).setRole(role)));
    }

    private void seedCorpus(Caller caller) throws IOException {
        String json = new String(new ClassPathResource("demo/dataset/corpus.json").getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        for (Object o : Json.arr(Json.parse(json))) {
            Map<String, Object> doc = Json.obj(o);
            String id = Json.str(doc, "id", "doc");
            String text = "# " + Json.str(doc, "title", id) + "\n\n" + Json.str(doc, "text", "");
            documents.ingest(caller, id + ".md", text.getBytes(StandardCharsets.UTF_8), "benchmark", "doc", null, Json.str(doc, "title", id));
        }
    }

    private void seedIssues(Organization org) throws IOException {
        String json = new String(new ClassPathResource("demo/sample-issues.json").getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        for (Object o : Json.arr(Json.parse(json))) {
            Map<String, Object> m = Json.obj(o);
            int n = (int) Json.num(m, "number", 0);
            if (issues.findByTenantIdAndRepoAndNumber(org.getId(), GitHubService.SAMPLE_REPO, n).isPresent()) continue;
            issues.save(SampleIssue.create().setTenantId(org.getId()).setRepo(GitHubService.SAMPLE_REPO).setNumber(n)
                    .setTitle(Json.str(m, "title", "")).setBody(Json.str(m, "body", "")).setLabels(Json.str(m, "labels", "")));
        }
    }
}
