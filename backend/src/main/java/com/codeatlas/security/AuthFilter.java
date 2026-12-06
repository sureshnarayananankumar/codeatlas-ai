package com.codeatlas.security;

import com.codeatlas.auth.ApiToken;
import com.codeatlas.auth.ApiTokenRepository;
import com.codeatlas.auth.UserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Instant;
import java.util.List;

/**
 * Authenticates "Authorization: Bearer ..." headers. Accepts either a short-lived access JWT or a
 * personal API token ("ca_" prefix, looked up by SHA-256 hash). SSE endpoints may pass the JWT as
 * an {@code access_token} query parameter because EventSource cannot set headers.
 */
public class AuthFilter extends OncePerRequestFilter {

    private final JwtService jwt;
    private final ApiTokenRepository tokens;
    private final UserRepository users;

    public AuthFilter(JwtService jwt, ApiTokenRepository tokens, UserRepository users) {
        this.jwt = jwt;
        this.tokens = tokens;
        this.users = users;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain) throws ServletException, IOException {
        String token = null;
        String h = req.getHeader("Authorization");
        if (h != null && h.startsWith("Bearer ")) {
            token = h.substring(7).trim();
        } else if (req.getRequestURI().endsWith("/stream") && req.getParameter("access_token") != null) {
            token = req.getParameter("access_token");
        }
        if (token != null && !token.isEmpty()) {
            AuthUser user = token.startsWith("ca_") ? fromApiToken(token) : fromJwt(token);
            if (user != null) {
                var auth = new UsernamePasswordAuthenticationToken(user, null,
                        List.of(new SimpleGrantedAuthority("ROLE_" + user.role().name())));
                SecurityContextHolder.getContext().setAuthentication(auth);
            }
        }
        chain.doFilter(req, res);
    }

    private AuthUser fromJwt(String token) {
        JwtService.Claims c = jwt.verify(token, "access");
        return c == null ? null : new AuthUser(c.userId(), c.tenantId(), c.email(), c.role(), false);
    }

    private AuthUser fromApiToken(String token) {
        ApiToken t = tokens.findByTokenHash(CryptoService.sha256(token)).orElse(null);
        if (t == null || t.isRevoked() || (t.getExpiresAt() != null && t.getExpiresAt().isBefore(Instant.now()))) return null;
        return users.findById(t.getUserId()).filter(u -> u.isEnabled()).map(u -> {
            t.setLastUsedAt(Instant.now());
            tokens.save(t);
            // API tokens never carry more than DEVELOPER rights, regardless of the owner's role.
            Role role = u.getRole().atLeast(Role.DEVELOPER) ? Role.DEVELOPER : u.getRole();
            return new AuthUser(u.getId(), u.getTenantId(), u.getEmail(), role, true);
        }).orElse(null);
    }
}
