package com.codeatlas.gateway;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "model_usage")
public class ModelUsage {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    private UUID tenantId;
    private UUID userId;
    private String provider;
    private String model;
    private String operation;
    private String feature;
    private long inputTokens;
    private long outputTokens;
    private BigDecimal costUsd;
    private long latencyMs;
    private boolean success;
    private String error;
    private String fallbackFrom;
    private Instant createdAt = Instant.now();

    protected ModelUsage() {
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public ModelUsage setTenantId(UUID tenantId) {
        this.tenantId = tenantId;
        return this;
    }

    public UUID getUserId() {
        return userId;
    }

    public ModelUsage setUserId(UUID userId) {
        this.userId = userId;
        return this;
    }

    public String getProvider() {
        return provider;
    }

    public ModelUsage setProvider(String provider) {
        this.provider = provider;
        return this;
    }

    public String getModel() {
        return model;
    }

    public ModelUsage setModel(String model) {
        this.model = model;
        return this;
    }

    public String getOperation() {
        return operation;
    }

    public ModelUsage setOperation(String operation) {
        this.operation = operation;
        return this;
    }

    public String getFeature() {
        return feature;
    }

    public ModelUsage setFeature(String feature) {
        this.feature = feature;
        return this;
    }

    public long getInputTokens() {
        return inputTokens;
    }

    public ModelUsage setInputTokens(long inputTokens) {
        this.inputTokens = inputTokens;
        return this;
    }

    public long getOutputTokens() {
        return outputTokens;
    }

    public ModelUsage setOutputTokens(long outputTokens) {
        this.outputTokens = outputTokens;
        return this;
    }

    public BigDecimal getCostUsd() {
        return costUsd;
    }

    public ModelUsage setCostUsd(BigDecimal costUsd) {
        this.costUsd = costUsd;
        return this;
    }

    public long getLatencyMs() {
        return latencyMs;
    }

    public ModelUsage setLatencyMs(long latencyMs) {
        this.latencyMs = latencyMs;
        return this;
    }

    public boolean isSuccess() {
        return success;
    }

    public ModelUsage setSuccess(boolean success) {
        this.success = success;
        return this;
    }

    public String getError() {
        return error;
    }

    public ModelUsage setError(String error) {
        this.error = error;
        return this;
    }

    public String getFallbackFrom() {
        return fallbackFrom;
    }

    public ModelUsage setFallbackFrom(String fallbackFrom) {
        this.fallbackFrom = fallbackFrom;
        return this;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public ModelUsage setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
        return this;
    }

    /** Factory for new instances. */
    public static ModelUsage create() {
        return new ModelUsage();
    }
}
