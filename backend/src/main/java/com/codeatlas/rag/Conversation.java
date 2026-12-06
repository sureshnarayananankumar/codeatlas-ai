package com.codeatlas.rag;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "conversations")
public class Conversation {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    private UUID tenantId;
    private UUID userId;
    private String title;
    private String provider;
    private String model;
    private boolean useRag;
    private Instant createdAt = Instant.now();
    private Instant updatedAt = Instant.now();

    protected Conversation() {
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public Conversation setTenantId(UUID tenantId) {
        this.tenantId = tenantId;
        return this;
    }

    public UUID getUserId() {
        return userId;
    }

    public Conversation setUserId(UUID userId) {
        this.userId = userId;
        return this;
    }

    public String getTitle() {
        return title;
    }

    public Conversation setTitle(String title) {
        this.title = title;
        return this;
    }

    public String getProvider() {
        return provider;
    }

    public Conversation setProvider(String provider) {
        this.provider = provider;
        return this;
    }

    public String getModel() {
        return model;
    }

    public Conversation setModel(String model) {
        this.model = model;
        return this;
    }

    public boolean isUseRag() {
        return useRag;
    }

    public Conversation setUseRag(boolean useRag) {
        this.useRag = useRag;
        return this;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Conversation setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
        return this;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Conversation setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
        return this;
    }

    /** Factory for new instances. */
    public static Conversation create() {
        return new Conversation();
    }
}
