package com.codeatlas.github;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** Encrypted GitHub token. Write access is off unless an admin enables it; writes still need per-action approval. */
@Entity
@Table(name = "github_connections")
public class GithubConnection {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    private UUID tenantId;
    @Column(columnDefinition = "text")
    private String tokenCipher;
    private String tokenHint;
    private String login;
    private boolean writeEnabled;
    private UUID createdBy;
    private Instant createdAt = Instant.now();

    protected GithubConnection() {
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public GithubConnection setTenantId(UUID tenantId) {
        this.tenantId = tenantId;
        return this;
    }

    public String getTokenCipher() {
        return tokenCipher;
    }

    public GithubConnection setTokenCipher(String tokenCipher) {
        this.tokenCipher = tokenCipher;
        return this;
    }

    public String getTokenHint() {
        return tokenHint;
    }

    public GithubConnection setTokenHint(String tokenHint) {
        this.tokenHint = tokenHint;
        return this;
    }

    public String getLogin() {
        return login;
    }

    public GithubConnection setLogin(String login) {
        this.login = login;
        return this;
    }

    public boolean isWriteEnabled() {
        return writeEnabled;
    }

    public GithubConnection setWriteEnabled(boolean writeEnabled) {
        this.writeEnabled = writeEnabled;
        return this;
    }

    public UUID getCreatedBy() {
        return createdBy;
    }

    public GithubConnection setCreatedBy(UUID createdBy) {
        this.createdBy = createdBy;
        return this;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public GithubConnection setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
        return this;
    }

    /** Factory for new instances. */
    public static GithubConnection create() {
        return new GithubConnection();
    }
}
