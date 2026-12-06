package com.codeatlas.admin;

import com.codeatlas.audit.AuditService;
import com.codeatlas.auth.User;
import com.codeatlas.auth.UserRepository;
import com.codeatlas.common.ApiException;
import com.codeatlas.common.Maps;
import com.codeatlas.config.AppProperties;
import com.codeatlas.security.CryptoService;
import com.codeatlas.security.CurrentUser;
import com.codeatlas.security.Role;
import com.codeatlas.tenant.Organization;
import com.codeatlas.tenant.OrganizationRepository;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.lang.management.ManagementFactory;
import java.util.Map;

@Tag(name = "Administration")
@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private final OrganizationRepository orgs;
    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final JdbcTemplate jdbc;
    private final CryptoService crypto;
    private final AppProperties props;
    private final AuditService audit;

    public AdminController(OrganizationRepository orgs, UserRepository users, PasswordEncoder encoder, JdbcTemplate jdbc, CryptoService crypto,
                           AppProperties props, AuditService audit) {
        this.orgs = orgs;
        this.users = users;
        this.encoder = encoder;
        this.jdbc = jdbc;
        this.crypto = crypto;
        this.props = props;
        this.audit = audit;
    }

    @GetMapping("/system")
    public Map<String, Object> system() {
        CurrentUser.require(Role.ADMIN);
        String pg = jdbc.queryForObject("SELECT version()", String.class);
        String vector = jdbc.queryForList("SELECT extversion FROM pg_extension WHERE extname = 'vector'", String.class).stream().findFirst().orElse("missing");
        Integer migrations = jdbc.queryForObject("SELECT count(*) FROM flyway_schema_history WHERE success", Integer.class);
        return Maps.of("version", "1.0.0", "java", System.getProperty("java.version"), "uptimeSeconds", ManagementFactory.getRuntimeMXBean().getUptime() / 1000,
                "postgres", pg, "pgvector", vector, "migrationsApplied", migrations, "encryptionConfigured", crypto.configured(),
                "jwtSecretConfigured", props.security().jwtSecret() != null && props.security().jwtSecret().length() >= 32,
                "integrations", Maps.of("redis", props.integrations().redisEnabled(), "kafka", props.integrations().kafkaEnabled(),
                        "opensearch", props.integrations().opensearchUrl() != null && !props.integrations().opensearchUrl().isBlank()),
                "demoMode", props.demo().enabled());
    }

    @GetMapping("/organization")
    public Map<String, Object> organization() {
        CurrentUser.require(Role.ADMIN);
        Organization o = orgs.findById(CurrentUser.get().tenantId()).orElseThrow(() -> ApiException.notFound("Organization"));
        return view(o);
    }

    public record OrgUpdate(@Size(max = 120) String name, @Min(10_000) @Max(1_000_000_000) Long monthlyTokenBudget) {
    }

    @PatchMapping("/organization")
    public Map<String, Object> update(@Valid @RequestBody OrgUpdate req) {
        CurrentUser.require(Role.ADMIN);
        Organization o = orgs.findById(CurrentUser.get().tenantId()).orElseThrow(() -> ApiException.notFound("Organization"));
        if (req.name() != null && !req.name().isBlank()) o.setName(req.name());
        if (req.monthlyTokenBudget() != null) o.setMonthlyTokenBudget(req.monthlyTokenBudget());
        orgs.save(o);
        audit.record("ORGANIZATION_UPDATED", o.getSlug(), "budget=" + o.getMonthlyTokenBudget());
        return view(o);
    }

    public record NewTenant(@NotBlank @Size(max = 120) String name, @NotBlank @Pattern(regexp = "[a-z0-9-]{3,60}") String slug,
                            @NotBlank @Email String adminEmail, @NotBlank @Size(min = 12, max = 200) String adminPassword) {
    }

    /** Creates a new isolated tenant with its first administrator. Not available to demo organisations. */
    @PostMapping("/organizations")
    public Map<String, Object> createTenant(@Valid @RequestBody NewTenant req) {
        CurrentUser.require(Role.ADMIN);
        Organization mine = orgs.findById(CurrentUser.get().tenantId()).orElseThrow();
        if (mine.isDemo()) throw new ApiException(HttpStatus.FORBIDDEN, "Tenant creation is disabled in the demo organisation");
        if (orgs.findBySlug(req.slug()).isPresent()) throw new ApiException(HttpStatus.CONFLICT, "Slug already used");
        if (users.findByEmailIgnoreCase(req.adminEmail()).isPresent()) throw new ApiException(HttpStatus.CONFLICT, "E-mail already registered");
        Organization o = orgs.save(Organization.create().setName(req.name()).setSlug(req.slug()));
        users.save(User.create().setTenantId(o.getId()).setEmail(req.adminEmail().toLowerCase()).setDisplayName("Administrator")
                .setPasswordHash(encoder.encode(req.adminPassword())).setRole(Role.ADMIN));
        audit.record("TENANT_CREATED", req.slug(), "admin=" + req.adminEmail());
        return view(o);
    }

    static Map<String, Object> view(Organization o) {
        return Maps.of("id", o.getId(), "name", o.getName(), "slug", o.getSlug(), "plan", o.getPlan(), "monthlyTokenBudget", o.getMonthlyTokenBudget(),
                "demo", o.isDemo(), "createdAt", o.getCreatedAt());
    }
}
