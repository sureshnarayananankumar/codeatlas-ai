package com.codeatlas.eval;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "eval_runs")
public class EvalRun {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    private UUID tenantId;
    private UUID userId;
    private String kind;
    private String status;
    @Column(columnDefinition = "text")
    private String config;
    @Column(columnDefinition = "text")
    private String results;
    private String error;
    private Instant startedAt = Instant.now();
    private Instant finishedAt;

    protected EvalRun() {
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public EvalRun setTenantId(UUID tenantId) {
        this.tenantId = tenantId;
        return this;
    }

    public UUID getUserId() {
        return userId;
    }

    public EvalRun setUserId(UUID userId) {
        this.userId = userId;
        return this;
    }

    public String getKind() {
        return kind;
    }

    public EvalRun setKind(String kind) {
        this.kind = kind;
        return this;
    }

    public String getStatus() {
        return status;
    }

    public EvalRun setStatus(String status) {
        this.status = status;
        return this;
    }

    public String getConfig() {
        return config;
    }

    public EvalRun setConfig(String config) {
        this.config = config;
        return this;
    }

    public String getResults() {
        return results;
    }

    public EvalRun setResults(String results) {
        this.results = results;
        return this;
    }

    public String getError() {
        return error;
    }

    public EvalRun setError(String error) {
        this.error = error;
        return this;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public EvalRun setStartedAt(Instant startedAt) {
        this.startedAt = startedAt;
        return this;
    }

    public Instant getFinishedAt() {
        return finishedAt;
    }

    public EvalRun setFinishedAt(Instant finishedAt) {
        this.finishedAt = finishedAt;
        return this;
    }

    /** Factory for new instances. */
    public static EvalRun create() {
        return new EvalRun();
    }
}
