package com.codeatlas.code;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "code_repositories")
public class CodeRepository {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    private UUID tenantId;
    private String fullName;
    private String defaultBranch;
    private String source;
    private int fileCount;
    @Column(columnDefinition = "text")
    private String languages;
    private String status = "PENDING";
    private String error;
    private Instant indexedAt;
    private Instant createdAt = Instant.now();

    protected CodeRepository() {
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public CodeRepository setTenantId(UUID tenantId) {
        this.tenantId = tenantId;
        return this;
    }

    public String getFullName() {
        return fullName;
    }

    public CodeRepository setFullName(String fullName) {
        this.fullName = fullName;
        return this;
    }

    public String getDefaultBranch() {
        return defaultBranch;
    }

    public CodeRepository setDefaultBranch(String defaultBranch) {
        this.defaultBranch = defaultBranch;
        return this;
    }

    public String getSource() {
        return source;
    }

    public CodeRepository setSource(String source) {
        this.source = source;
        return this;
    }

    public int getFileCount() {
        return fileCount;
    }

    public CodeRepository setFileCount(int fileCount) {
        this.fileCount = fileCount;
        return this;
    }

    public String getLanguages() {
        return languages;
    }

    public CodeRepository setLanguages(String languages) {
        this.languages = languages;
        return this;
    }

    public String getStatus() {
        return status;
    }

    public CodeRepository setStatus(String status) {
        this.status = status;
        return this;
    }

    public String getError() {
        return error;
    }

    public CodeRepository setError(String error) {
        this.error = error;
        return this;
    }

    public Instant getIndexedAt() {
        return indexedAt;
    }

    public CodeRepository setIndexedAt(Instant indexedAt) {
        this.indexedAt = indexedAt;
        return this;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public CodeRepository setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
        return this;
    }

    /** Factory for new instances. */
    public static CodeRepository create() {
        return new CodeRepository();
    }
}
