package com.codeatlas.audit;

import com.codeatlas.agents.AgentRegistry;
import com.codeatlas.common.Maps;
import com.codeatlas.config.AppProperties;
import com.codeatlas.security.CurrentUser;
import com.codeatlas.security.Role;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Security and governance: audit trail, security events and the effective policy configuration. */
@Tag(name = "Security and governance")
@RestController
@RequestMapping("/api/governance")
public class GovernanceController {

    private final AuditLogRepository audit;
    private final SecurityEventRepository events;
    private final AppProperties props;

    public GovernanceController(AuditLogRepository audit, SecurityEventRepository events, AppProperties props) {
        this.audit = audit;
        this.events = events;
        this.props = props;
    }

    @GetMapping("/audit")
    public Map<String, Object> audit(@RequestParam(defaultValue = "0") int page, @RequestParam(required = false) String action) {
        CurrentUser.require(Role.MAINTAINER);
        UUID t = CurrentUser.get().tenantId();
        PageRequest pr = PageRequest.of(Math.max(0, page), 50);
        Page<AuditLog> p = action == null || action.isBlank() ? audit.findByTenantIdOrderByAtDesc(t, pr) : audit.findByTenantIdAndActionOrderByAtDesc(t, action, pr);
        return Maps.of("page", p.getNumber(), "totalPages", p.getTotalPages(), "total", p.getTotalElements(), "items", p.getContent().stream().map(a -> Maps.of(
                "id", a.getId(), "actor", a.getActor(), "action", a.getAction(), "target", a.getTarget(), "details", a.getDetails(), "ip", a.getIp(),
                "outcome", a.getOutcome(), "at", a.getAt())).toList());
    }

    @GetMapping("/security-events")
    public List<Map<String, Object>> securityEvents() {
        UUID t = CurrentUser.get().tenantId();
        return events.findTop100ByTenantIdOrderByAtDesc(t).stream().map(e -> Maps.of("id", e.getId(), "kind", e.getKind(), "score", e.getScore(),
                "details", e.getDetails(), "at", e.getAt())).toList();
    }

    @GetMapping("/policies")
    public Map<String, Object> policies() {
        AppProperties.Agents a = props.agents();
        return Maps.of(
                "authentication", "JWT (HS256, 30 min access / 12 h refresh); personal API tokens (SHA-256 hashed, max DEVELOPER rights)",
                "rbac", List.of("DEMO", "VIEWER", "DEVELOPER", "MAINTAINER", "ADMIN"),
                "rateLimits", Maps.of("perUserPerMinute", props.security().rateLimitPerMinute(), "demoPerMinute", props.security().demoRateLimitPerMinute(),
                        "anonymousPerMinute", props.security().anonymousRateLimitPerMinute(), "backend", props.integrations().redisEnabled() ? "redis" : "in-memory"),
                "agentBudgets", Maps.of("maxSteps", a.maxSteps(), "maxToolCalls", a.maxToolCalls(), "maxDelegationDepth", a.maxDepth(),
                        "maxTokens", a.maxTokens(), "timeoutSeconds", a.timeoutSeconds(), "approvalTimeoutSeconds", a.approvalTimeoutSeconds(),
                        "maxConcurrentRunsPerTenant", a.maxConcurrentRunsPerTenant()),
                "toolAllowLists", AgentRegistry.DEFINITIONS.stream().map(d -> Maps.of("agent", d.name(), "tools", d.tools().stream().sorted().toList())).toList(),
                "humanApprovalRequiredFor", List.of("post_issue_comment", "add_issue_labels"),
                "github", "Read-only by default; write requires an admin-enabled connection plus per-action approval; demo tenant never writes",
                "secrets", "Provider keys and GitHub tokens encrypted with AES-256-GCM; masked in every response; redacted from logs, traces and prompts",
                "promptInjection", "Heuristic detector on user input and tool/retrieved content; sources fenced; suspicious lines neutralised",
                "ssrf", "Outbound URLs: https only, no credentials, no internal/metadata addresses (DNS resolved), fixed GitHub hosts",
                "codeExecution", "Generated code is returned as text and never executed on the application host",
                "idempotency", "Idempotency-Key header on agent runs; repeated keys return the original run");
    }
}
