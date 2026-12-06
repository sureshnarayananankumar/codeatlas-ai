package com.codeatlas.gateway;

import com.codeatlas.security.AuthUser;
import com.codeatlas.security.CurrentUser;

import java.util.UUID;

/** Who a model call is made for. Captured explicitly so background agent threads keep tenant isolation. */
public record Caller(UUID tenantId, UUID userId, boolean demo, String feature) {

    public static Caller current(String feature) {
        AuthUser u = CurrentUser.get();
        return new Caller(u.tenantId(), u.userId(), u.isDemo(), feature);
    }

    public Caller withFeature(String f) {
        return new Caller(tenantId, userId, demo, f);
    }
}
