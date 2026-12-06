package com.codeatlas.auth;

import com.codeatlas.audit.AuditService;
import com.codeatlas.common.ApiException;
import com.codeatlas.security.AuthUser;
import com.codeatlas.security.CryptoService;
import com.codeatlas.security.CurrentUser;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Personal access tokens for the developer CLI and the MCP server. The plaintext is shown exactly once. */
@Tag(name = "API tokens")
@RestController
@RequestMapping("/api/tokens")
public class ApiTokenController {

    private final ApiTokenRepository tokens;
    private final AuditService audit;
    private final SecureRandom random = new SecureRandom();

    public ApiTokenController(ApiTokenRepository tokens, AuditService audit) {
        this.tokens = tokens;
        this.audit = audit;
    }

    public record CreateToken(@NotBlank @Size(max = 80) String name, @Min(1) @Max(365) int days) {
    }

    @GetMapping
    public List<Map<String, Object>> list() {
        return tokens.findByUserIdOrderByCreatedAtDesc(CurrentUser.get().userId()).stream().map(t -> Map.<String, Object>of(
                "id", t.getId().toString(), "name", t.getName(), "prefix", t.getPrefix(), "scopes", t.getScopes(),
                "expiresAt", t.getExpiresAt() == null ? "" : t.getExpiresAt().toString(),
                "lastUsedAt", t.getLastUsedAt() == null ? "" : t.getLastUsedAt().toString(), "revoked", t.isRevoked())).toList();
    }

    @PostMapping
    public Map<String, Object> create(@Valid @RequestBody CreateToken req) {
        AuthUser me = CurrentUser.get();
        CurrentUser.denyDemo("Creating API tokens");
        if (me.apiToken()) throw ApiException.badRequest("API tokens cannot create other tokens");
        byte[] b = new byte[24];
        random.nextBytes(b);
        String plain = "ca_" + HexFormat.of().formatHex(b);
        ApiToken t = tokens.save(ApiToken.create().setTenantId(me.tenantId()).setUserId(me.userId()).setName(req.name())
                .setTokenHash(CryptoService.sha256(plain)).setPrefix(plain.substring(0, 10)).setScopes("read,agents")
                .setExpiresAt(Instant.now().plus(Duration.ofDays(req.days()))));
        audit.record("API_TOKEN_CREATED", t.getPrefix(), "name=" + req.name());
        return Map.of("id", t.getId().toString(), "token", plain, "expiresAt", t.getExpiresAt().toString(),
                "note", "Copy this token now. It is not shown again.");
    }

    @DeleteMapping("/{id}")
    public Map<String, Object> revoke(@PathVariable UUID id) {
        ApiToken t = tokens.findByIdAndUserId(id, CurrentUser.get().userId()).orElseThrow(() -> ApiException.notFound("Token"));
        t.setRevoked(true);
        tokens.save(t);
        audit.record("API_TOKEN_REVOKED", t.getPrefix(), null);
        return Map.of("revoked", true);
    }
}
