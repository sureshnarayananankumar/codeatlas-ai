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
@Table(name = "security_events")
public class SecurityEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private UUID tenantId;
    private String kind;
    private Double score;
    @Column(columnDefinition = "text")
    private String details;
    private Instant at = Instant.now();

    protected SecurityEvent() {
    }

    public Long getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public SecurityEvent setTenantId(UUID tenantId) {
        this.tenantId = tenantId;
        return this;
    }

    public String getKind() {
        return kind;
    }

    public SecurityEvent setKind(String kind) {
        this.kind = kind;
        return this;
    }

    public Double getScore() {
        return score;
    }

    public SecurityEvent setScore(Double score) {
        this.score = score;
        return this;
    }

    public String getDetails() {
        return details;
    }

    public SecurityEvent setDetails(String details) {
        this.details = details;
        return this;
    }

    public Instant getAt() {
        return at;
    }

    public SecurityEvent setAt(Instant at) {
        this.at = at;
        return this;
    }

    /** Factory for new instances. */
    public static SecurityEvent create() {
        return new SecurityEvent();
    }
}
