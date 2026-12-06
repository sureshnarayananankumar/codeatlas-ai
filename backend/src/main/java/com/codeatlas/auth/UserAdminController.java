package com.codeatlas.auth;

import com.codeatlas.audit.AuditService;
import com.codeatlas.common.ApiException;
import com.codeatlas.security.AuthUser;
import com.codeatlas.security.CurrentUser;
import com.codeatlas.security.Role;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Tag(name = "User management")
@RestController
@RequestMapping("/api/admin/users")
public class UserAdminController {

    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final AuditService audit;

    public UserAdminController(UserRepository users, PasswordEncoder encoder, AuditService audit) {
        this.users = users;
        this.encoder = encoder;
        this.audit = audit;
    }

    public record CreateUser(@NotBlank @Email String email, @NotBlank @Size(max = 120) String displayName,
                             @NotBlank @Size(min = 12, max = 200) String password, @NotNull Role role) {
    }

    public record UpdateUser(Role role, Boolean enabled) {
    }

    @GetMapping
    public List<Map<String, Object>> list() {
        CurrentUser.require(Role.ADMIN);
        return users.findByTenantIdOrderByCreatedAtAsc(CurrentUser.get().tenantId()).stream().map(UserAdminController::view).toList();
    }

    @PostMapping
    public Map<String, Object> create(@Valid @RequestBody CreateUser req) {
        CurrentUser.require(Role.ADMIN);
        AuthUser me = CurrentUser.get();
        if (users.findByEmailIgnoreCase(req.email()).isPresent()) throw new ApiException(HttpStatus.CONFLICT, "E-mail already registered");
        User u = users.save(User.create().setTenantId(me.tenantId()).setEmail(req.email().toLowerCase()).setDisplayName(req.displayName())
                .setPasswordHash(encoder.encode(req.password())).setRole(req.role()));
        audit.record("USER_CREATED", u.getEmail(), "role=" + req.role());
        return view(u);
    }

    @PatchMapping("/{id}")
    public Map<String, Object> update(@PathVariable UUID id, @RequestBody UpdateUser req) {
        CurrentUser.require(Role.ADMIN);
        AuthUser me = CurrentUser.get();
        User u = users.findByIdAndTenantId(id, me.tenantId()).orElseThrow(() -> ApiException.notFound("User"));
        if (u.getId().equals(me.userId()) && (req.role() != null && req.role() != Role.ADMIN || Boolean.FALSE.equals(req.enabled()))) {
            throw ApiException.badRequest("You cannot demote or disable yourself");
        }
        if (req.role() != null) u.setRole(req.role());
        if (req.enabled() != null) u.setEnabled(req.enabled());
        users.save(u);
        audit.record("USER_UPDATED", u.getEmail(), "role=" + u.getRole() + " enabled=" + u.isEnabled());
        return view(u);
    }

    static Map<String, Object> view(User u) {
        return Map.of("id", u.getId().toString(), "email", u.getEmail(), "displayName", u.getDisplayName(), "role", u.getRole().name(),
                "enabled", u.isEnabled(), "lastLoginAt", u.getLastLoginAt() == null ? "" : u.getLastLoginAt().toString(),
                "createdAt", u.getCreatedAt().toString());
    }
}
