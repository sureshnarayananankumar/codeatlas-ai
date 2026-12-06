package com.codeatlas.security;

import java.util.UUID;

/** Authenticated principal stored in the security context. */
public record AuthUser(UUID userId, UUID tenantId, String email, Role role, boolean apiToken) {

    public boolean isDemo() {
        return role == Role.DEMO;
    }
}
