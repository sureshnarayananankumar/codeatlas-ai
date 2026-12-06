package com.codeatlas.security;

import com.codeatlas.common.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

public final class CurrentUser {

    private CurrentUser() {
    }

    public static AuthUser get() {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        if (a == null || !(a.getPrincipal() instanceof AuthUser u)) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Not authenticated");
        }
        return u;
    }

    public static void require(Role role) {
        AuthUser u = get();
        if (!u.role().atLeast(role)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Requires role " + role);
        }
    }

    public static void denyDemo(String what) {
        if (get().isDemo()) {
            throw new ApiException(HttpStatus.FORBIDDEN, what + " is not available in the public demo account");
        }
    }
}
