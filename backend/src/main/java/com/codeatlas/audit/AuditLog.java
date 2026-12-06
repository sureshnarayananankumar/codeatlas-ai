package com.codeatlas.audit;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "audit_logs")
public class AuditLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private UUID tenantId;
    private String actor;
    private String action;
    private String target;
    @Column(columnDefinition = "text")
    private String details;
    private String ip;
    private String outcome = "SUCCESS";
    private Instant at = Instant.now();

    protected AuditLog() {
    }

    public Long getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public AuditLog setTenantId(UUID tenantId) {
        this.tenantId = tenantId;
        return this;
    }

    public String getActor() {
        return actor;
    }

    public AuditLog setActor(String actor) {
        this.actor = actor;
        return this;
    }

    public String getAction() {
        return action;
    }

    public AuditLog setAction(String action) {
        this.action = action;
        return this;
    }

    public String getTarget() {
        return target;
    }

    public AuditLog setTarget(String target) {
        this.target = target;
        return this;
    }

    public String getDetails() {
        return details;
    }

    public AuditLog setDetails(String details) {
        this.details = details;
        return this;
    }

    public String getIp() {
        return ip;
    }

    public AuditLog setIp(String ip) {
        this.ip = ip;
        return this;
    }

    public String getOutcome() {
        return outcome;
    }

    public AuditLog setOutcome(String outcome) {
        this.outcome = outcome;
        return this;
    }

    public Instant getAt() {
        return at;
    }

    public AuditLog setAt(Instant at) {
        this.at = at;
        return this;
    }

    /** Factory for new instances. */
    public static AuditLog create() {
        return new AuditLog();
    }
}
