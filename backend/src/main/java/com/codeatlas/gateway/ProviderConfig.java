package com.codeatlas.gateway;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** Per-tenant provider settings. The API key is stored AES-GCM encrypted and never returned. */
@Entity
@Table(name = "provider_configs")
public class ProviderConfig {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    private UUID tenantId;
    private String provider;
    private String displayName;
    private String baseUrl;
    @Column(columnDefinition = "text")
    private String apiKeyCipher;
    private String apiKeyHint;
    private String chatModel;
    private String embeddingModel;
    private String region;
    private boolean enabled = true;
    private int priority = 100;
    private String lastHealth = "UNKNOWN";
    private Instant lastHealthAt;
    private Long lastHealthMs;
    private Instant createdAt = Instant.now();

    protected ProviderConfig() {
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public ProviderConfig setTenantId(UUID tenantId) {
        this.tenantId = tenantId;
        return this;
    }

    public String getProvider() {
        return provider;
    }

    public ProviderConfig setProvider(String provider) {
        this.provider = provider;
        return this;
    }

    public String getDisplayName() {
        return displayName;
    }

    public ProviderConfig setDisplayName(String displayName) {
        this.displayName = displayName;
        return this;
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public ProviderConfig setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
        return this;
    }

    public String getApiKeyCipher() {
        return apiKeyCipher;
    }

    public ProviderConfig setApiKeyCipher(String apiKeyCipher) {
        this.apiKeyCipher = apiKeyCipher;
        return this;
    }

    public String getApiKeyHint() {
        return apiKeyHint;
    }

    public ProviderConfig setApiKeyHint(String apiKeyHint) {
        this.apiKeyHint = apiKeyHint;
        return this;
    }

    public String getChatModel() {
        return chatModel;
    }

    public ProviderConfig setChatModel(String chatModel) {
        this.chatModel = chatModel;
        return this;
    }

    public String getEmbeddingModel() {
        return embeddingModel;
    }

    public ProviderConfig setEmbeddingModel(String embeddingModel) {
        this.embeddingModel = embeddingModel;
        return this;
    }

    public String getRegion() {
        return region;
    }

    public ProviderConfig setRegion(String region) {
        this.region = region;
        return this;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public ProviderConfig setEnabled(boolean enabled) {
        this.enabled = enabled;
        return this;
    }

    public int getPriority() {
        return priority;
    }

    public ProviderConfig setPriority(int priority) {
        this.priority = priority;
        return this;
    }

    public String getLastHealth() {
        return lastHealth;
    }

    public ProviderConfig setLastHealth(String lastHealth) {
        this.lastHealth = lastHealth;
        return this;
    }

    public Instant getLastHealthAt() {
        return lastHealthAt;
    }

    public ProviderConfig setLastHealthAt(Instant lastHealthAt) {
        this.lastHealthAt = lastHealthAt;
        return this;
    }

    public Long getLastHealthMs() {
        return lastHealthMs;
    }

    public ProviderConfig setLastHealthMs(Long lastHealthMs) {
        this.lastHealthMs = lastHealthMs;
        return this;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public ProviderConfig setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
        return this;
    }

    /** Factory for new instances. */
    public static ProviderConfig create() {
        return new ProviderConfig();
    }
}
