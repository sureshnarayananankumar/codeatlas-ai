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
@Table(name = "approvals")
public class Approval {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    private UUID tenantId;
    private UUID runId;
    private String agent;
    private String action;
    @Column(columnDefinition = "text")
    private String details;
    private String status = "PENDING";
    private String decidedBy;
    private String comment;
    private Instant createdAt = Instant.now();
    private Instant decidedAt;

    protected Approval() {
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public Approval setTenantId(UUID tenantId) {
        this.tenantId = tenantId;
        return this;
    }

    public UUID getRunId() {
        return runId;
    }

    public Approval setRunId(UUID runId) {
        this.runId = runId;
        return this;
    }

    public String getAgent() {
        return agent;
    }

    public Approval setAgent(String agent) {
        this.agent = agent;
        return this;
    }

    public String getAction() {
        return action;
    }

    public Approval setAction(String action) {
        this.action = action;
        return this;
    }

    public String getDetails() {
        return details;
    }

    public Approval setDetails(String details) {
        this.details = details;
        return this;
    }

    public String getStatus() {
        return status;
    }

    public Approval setStatus(String status) {
        this.status = status;
        return this;
    }

    public String getDecidedBy() {
        return decidedBy;
    }

    public Approval setDecidedBy(String decidedBy) {
        this.decidedBy = decidedBy;
        return this;
    }

    public String getComment() {
        return comment;
    }

    public Approval setComment(String comment) {
        this.comment = comment;
        return this;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Approval setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
        return this;
    }

    public Instant getDecidedAt() {
        return decidedAt;
    }

    public Approval setDecidedAt(Instant decidedAt) {
        this.decidedAt = decidedAt;
        return this;
    }

    /** Factory for new instances. */
    public static Approval create() {
        return new Approval();
    }
}
