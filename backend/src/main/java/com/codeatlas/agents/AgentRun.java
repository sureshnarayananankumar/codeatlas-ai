package com.codeatlas.agents;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "agent_runs")
public class AgentRun {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    private UUID tenantId;
    private UUID userId;
    private String workflow;
    private String goal;
    @Column(columnDefinition = "text")
    private String inputs;
    private String status;
    @Column(columnDefinition = "text")
    private String summary;
    private String error;
    private long totalTokens;
    private int toolCalls;
    private int steps;
    private String idempotencyKey;
    private Instant startedAt = Instant.now();
    private Instant finishedAt;
    private Long durationMs;

    protected AgentRun() {
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public AgentRun setTenantId(UUID tenantId) {
        this.tenantId = tenantId;
        return this;
    }

    public UUID getUserId() {
        return userId;
    }

    public AgentRun setUserId(UUID userId) {
        this.userId = userId;
        return this;
    }

    public String getWorkflow() {
        return workflow;
    }

    public AgentRun setWorkflow(String workflow) {
        this.workflow = workflow;
        return this;
    }

    public String getGoal() {
        return goal;
    }

    public AgentRun setGoal(String goal) {
        this.goal = goal;
        return this;
    }

    public String getInputs() {
        return inputs;
    }

    public AgentRun setInputs(String inputs) {
        this.inputs = inputs;
        return this;
    }

    public String getStatus() {
        return status;
    }

    public AgentRun setStatus(String status) {
        this.status = status;
        return this;
    }

    public String getSummary() {
        return summary;
    }

    public AgentRun setSummary(String summary) {
        this.summary = summary;
        return this;
    }

    public String getError() {
        return error;
    }

    public AgentRun setError(String error) {
        this.error = error;
        return this;
    }

    public long getTotalTokens() {
        return totalTokens;
    }

    public AgentRun setTotalTokens(long totalTokens) {
        this.totalTokens = totalTokens;
        return this;
    }

    public int getToolCalls() {
        return toolCalls;
    }

    public AgentRun setToolCalls(int toolCalls) {
        this.toolCalls = toolCalls;
        return this;
    }

    public int getSteps() {
        return steps;
    }

    public AgentRun setSteps(int steps) {
        this.steps = steps;
        return this;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public AgentRun setIdempotencyKey(String idempotencyKey) {
        this.idempotencyKey = idempotencyKey;
        return this;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public AgentRun setStartedAt(Instant startedAt) {
        this.startedAt = startedAt;
        return this;
    }

    public Instant getFinishedAt() {
        return finishedAt;
    }

    public AgentRun setFinishedAt(Instant finishedAt) {
        this.finishedAt = finishedAt;
        return this;
    }

    public Long getDurationMs() {
        return durationMs;
    }

    public AgentRun setDurationMs(Long durationMs) {
        this.durationMs = durationMs;
        return this;
    }

    /** Factory for new instances. */
    public static AgentRun create() {
        return new AgentRun();
    }
}
