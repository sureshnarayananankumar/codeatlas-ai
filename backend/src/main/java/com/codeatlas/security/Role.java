package com.codeatlas.security;

/** Ordered from least to most privileged. DEMO is a restricted read/run role for the public demo. */
public enum Role {
    DEMO, VIEWER, DEVELOPER, MAINTAINER, ADMIN;

    public boolean atLeast(Role other) {
        return this != DEMO && this.ordinal() >= other.ordinal();
    }
}
