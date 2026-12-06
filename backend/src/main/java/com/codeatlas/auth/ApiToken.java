package com.codeatlas.auth;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** Personal access token for the CLI and MCP server. Only a SHA-256 hash is stored. */
@Entity
@Table(name = "api_tokens")
public class ApiToken {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    private UUID tenantId;
    private UUID userId;
    private String name;
    private String tokenHash;
    private String prefix;
    private String scopes = "read";
    private Instant expiresAt;
    private Instant lastUsedAt;
    private boolean revoked;
    private Instant createdAt = Instant.now();

    protected ApiToken() {
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public ApiToken setTenantId(UUID tenantId) {
        this.tenantId = tenantId;
        return this;
    }

    public UUID getUserId() {
        return userId;
    }

    public ApiToken setUserId(UUID userId) {
        this.userId = userId;
        return this;
    }

    public String getName() {
        return name;
    }

    public ApiToken setName(String name) {
        this.name = name;
        return this;
    }

    public String getTokenHash() {
        return tokenHash;
    }

    public ApiToken setTokenHash(String tokenHash) {
        this.tokenHash = tokenHash;
        return this;
    }

    public String getPrefix() {
        return prefix;
    }

    public ApiToken setPrefix(String prefix) {
        this.prefix = prefix;
        return this;
    }

    public String getScopes() {
        return scopes;
    }

    public ApiToken setScopes(String scopes) {
        this.scopes = scopes;
        return this;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public ApiToken setExpiresAt(Instant expiresAt) {
        this.expiresAt = expiresAt;
        return this;
    }

    public Instant getLastUsedAt() {
        return lastUsedAt;
    }

    public ApiToken setLastUsedAt(Instant lastUsedAt) {
        this.lastUsedAt = lastUsedAt;
        return this;
    }

    public boolean isRevoked() {
        return revoked;
    }

    public ApiToken setRevoked(boolean revoked) {
        this.revoked = revoked;
        return this;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public ApiToken setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
        return this;
    }

    /** Factory for new instances. */
    public static ApiToken create() {
        return new ApiToken();
    }
}
