package com.codeatlas.tenant;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** A tenant. Every row of tenant-owned data carries its id. */
@Entity
@Table(name = "organizations")
public class Organization {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    private String name;
    private String slug;
    private String plan = "standard";
    private long monthlyTokenBudget = 5_000_000L;
    private boolean demo;
    private Instant createdAt = Instant.now();

    protected Organization() {
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public Organization setName(String name) {
        this.name = name;
        return this;
    }

    public String getSlug() {
        return slug;
    }

    public Organization setSlug(String slug) {
        this.slug = slug;
        return this;
    }

    public String getPlan() {
        return plan;
    }

    public Organization setPlan(String plan) {
        this.plan = plan;
        return this;
    }

    public long getMonthlyTokenBudget() {
        return monthlyTokenBudget;
    }

    public Organization setMonthlyTokenBudget(long monthlyTokenBudget) {
        this.monthlyTokenBudget = monthlyTokenBudget;
        return this;
    }

    public boolean isDemo() {
        return demo;
    }

    public Organization setDemo(boolean demo) {
        this.demo = demo;
        return this;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Organization setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
        return this;
    }

    /** Factory for new instances. */
    public static Organization create() {
        return new Organization();
    }
}
