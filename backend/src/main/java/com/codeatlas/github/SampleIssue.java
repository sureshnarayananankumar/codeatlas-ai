package com.codeatlas.github;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** Synthetic issues used by the public demo so it never touches real repositories. */
@Entity
@Table(name = "sample_issues")
public class SampleIssue {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    private UUID tenantId;
    private String repo;
    private int number;
    private String title;
    @Column(columnDefinition = "text")
    private String body;
    private String state = "open";
    private String labels = "";
    private Instant createdAt = Instant.now();

    protected SampleIssue() {
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public SampleIssue setTenantId(UUID tenantId) {
        this.tenantId = tenantId;
        return this;
    }

    public String getRepo() {
        return repo;
    }

    public SampleIssue setRepo(String repo) {
        this.repo = repo;
        return this;
    }

    public int getNumber() {
        return number;
    }

    public SampleIssue setNumber(int number) {
        this.number = number;
        return this;
    }

    public String getTitle() {
        return title;
    }

    public SampleIssue setTitle(String title) {
        this.title = title;
        return this;
    }

    public String getBody() {
        return body;
    }

    public SampleIssue setBody(String body) {
        this.body = body;
        return this;
    }

    public String getState() {
        return state;
    }

    public SampleIssue setState(String state) {
        this.state = state;
        return this;
    }

    public String getLabels() {
        return labels;
    }

    public SampleIssue setLabels(String labels) {
        this.labels = labels;
        return this;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public SampleIssue setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
        return this;
    }

    /** Factory for new instances. */
    public static SampleIssue create() {
        return new SampleIssue();
    }
}
