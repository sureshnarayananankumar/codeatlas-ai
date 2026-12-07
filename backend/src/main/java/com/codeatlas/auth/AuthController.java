package com.codeatlas.auth;

import com.codeatlas.audit.AuditService;
import com.codeatlas.common.ApiException;
import com.codeatlas.config.AppProperties;
import com.codeatlas.security.Role;
import com.codeatlas.security.AuthUser;
import com.codeatlas.security.CurrentUser;
import com.codeatlas.security.JwtService;
import com.codeatlas.tenant.Organization;
import com.codeatlas.tenant.OrganizationRepository;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;

@Tag(name = "Authentication")
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private static final int MAX_FAILED = 5;
    private static final Duration LOCK = Duration.ofMinutes(15);

    private final UserRepository users;
    private final OrganizationRepository orgs;
    private final PasswordEncoder encoder;
    private final JwtService jwt;
    private final AuditService audit;
    private final AppProperties props;
    /** Hash checked when the e-mail does not exist, so response time does not reveal registered accounts. */
    private final String dummyHash;

    public AuthController(UserRepository users, OrganizationRepository orgs, PasswordEncoder encoder, JwtService jwt, AuditService audit,
                          AppProperties props) {
        this.users = users;
        this.orgs = orgs;
        this.encoder = encoder;
        this.jwt = jwt;
        this.audit = audit;
        this.props = props;
        this.dummyHash = encoder.encode("timing-equaliser-" + System.nanoTime());
    }

    public record LoginRequest(@NotBlank @Email @Size(max = 190) String email, @NotBlank @Size(max = 200) String password) {
    }

    public record RefreshRequest(@NotBlank String refreshToken) {
    }

    public record TokenResponse(String accessToken, String refreshToken, long expiresInSeconds, Map<String, Object> user) {
    }

    @PostMapping("/login")
    public TokenResponse login(@Valid @RequestBody LoginRequest req) {
        User u = users.findByEmailIgnoreCase(req.email().trim()).orElse(null);
        if (u == null) {
            encoder.matches(req.password(), dummyHash);
            audit.record(null, req.email(), "LOGIN", req.email(), "unknown user", "FAILURE");
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Invalid e-mail or password");
        }
        if (u.getLockedUntil() != null && u.getLockedUntil().isAfter(Instant.now())) {
            audit.record(u.getTenantId(), u.getEmail(), "LOGIN", u.getEmail(), "account locked", "FAILURE");
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "Too many failed attempts. Try again later.");
        }
        if (!u.isEnabled() || !encoder.matches(req.password(), u.getPasswordHash())) {
            int failed = u.getFailedLogins() + 1;
            u.setFailedLogins(failed);
            if (failed >= MAX_FAILED) {
                u.setLockedUntil(Instant.now().plus(LOCK));
                u.setFailedLogins(0);
            }
            users.save(u);
            audit.record(u.getTenantId(), u.getEmail(), "LOGIN", u.getEmail(), "bad credentials", "FAILURE");
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Invalid e-mail or password");
        }
        u.setFailedLogins(0);
        u.setLockedUntil(null);
        u.setLastLoginAt(Instant.now());
        users.save(u);
        audit.record(u.getTenantId(), u.getEmail(), "LOGIN", u.getEmail(), "role=" + u.getRole(), "SUCCESS");
        return tokens(u);
    }

    /**
     * One-click public demo session. Only works when demo mode is on, and only ever signs in as the seeded DEMO-role
     * user of the synthetic demo organisation: no administrative role, no private data, rate-limited like any
     * anonymous endpoint.
     */
    @PostMapping("/demo")
    public TokenResponse demo() {
        if (!props.demo().enabled()) throw new ApiException(HttpStatus.NOT_FOUND, "Demo mode is disabled");
        User u = users.findByEmailIgnoreCase(props.demo().demoEmail())
                .filter(User::isEnabled)
                .filter(x -> x.getRole() == Role.DEMO)
                .filter(x -> orgs.findById(x.getTenantId()).map(Organization::isDemo).orElse(false))
                .orElseThrow(() -> new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "The demo account is still being prepared. Retry in a minute."));
        u.setLastLoginAt(Instant.now());
        users.save(u);
        audit.record(u.getTenantId(), u.getEmail(), "LOGIN", u.getEmail(), "one-click demo", "SUCCESS");
        return tokens(u);
    }

    @PostMapping("/refresh")
    public TokenResponse refresh(@Valid @RequestBody RefreshRequest req) {
        JwtService.Claims c = jwt.verify(req.refreshToken(), "refresh");
        if (c == null) throw new ApiException(HttpStatus.UNAUTHORIZED, "Invalid refresh token");
        User u = users.findById(c.userId()).filter(User::isEnabled)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "User disabled"));
        return tokens(u);
    }

    @GetMapping("/me")
    public Map<String, Object> me() {
        AuthUser a = CurrentUser.get();
        User u = users.findById(a.userId()).orElseThrow(() -> ApiException.notFound("User"));
        return view(u);
    }

    private TokenResponse tokens(User u) {
        String access = jwt.issueAccess(u.getId(), u.getTenantId(), u.getEmail(), u.getRole());
        String refresh = jwt.issueRefresh(u.getId(), u.getTenantId(), u.getEmail(), u.getRole());
        return new TokenResponse(access, refresh, 30 * 60L, view(u));
    }

    Map<String, Object> view(User u) {
        Organization o = orgs.findById(u.getTenantId()).orElse(null);
        return Map.of("id", u.getId().toString(), "email", u.getEmail(), "displayName", u.getDisplayName(),
                "role", u.getRole().name(), "tenantId", u.getTenantId().toString(),
                "organization", o == null ? "" : o.getName(), "demo", o != null && o.isDemo());
    }
}
