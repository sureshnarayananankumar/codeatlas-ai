package com.codeatlas.documents;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "documents")
public class SourceDocument {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    private UUID tenantId;
    private String title;
    private String sourceName;
    private String contentType;
    private String kind = "doc";
    private String collection = "default";
    private UUID repositoryId;
    private long sizeBytes;
    private int chunkCount;
    private String status = "PENDING";
    private String error;
    private String sha256;
    private UUID createdBy;
    private Instant createdAt = Instant.now();

    protected SourceDocument() {
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public SourceDocument setTenantId(UUID tenantId) {
        this.tenantId = tenantId;
        return this;
    }

    public String getTitle() {
        return title;
    }

    public SourceDocument setTitle(String title) {
        this.title = title;
        return this;
    }

    public String getSourceName() {
        return sourceName;
    }

    public SourceDocument setSourceName(String sourceName) {
        this.sourceName = sourceName;
        return this;
    }

    public String getContentType() {
        return contentType;
    }

    public SourceDocument setContentType(String contentType) {
        this.contentType = contentType;
        return this;
    }

    public String getKind() {
        return kind;
    }

    public SourceDocument setKind(String kind) {
        this.kind = kind;
        return this;
    }

    public String getCollection() {
        return collection;
    }

    public SourceDocument setCollection(String collection) {
        this.collection = collection;
        return this;
    }

    public UUID getRepositoryId() {
        return repositoryId;
    }

    public SourceDocument setRepositoryId(UUID repositoryId) {
        this.repositoryId = repositoryId;
        return this;
    }

    public long getSizeBytes() {
        return sizeBytes;
    }

    public SourceDocument setSizeBytes(long sizeBytes) {
        this.sizeBytes = sizeBytes;
        return this;
    }

    public int getChunkCount() {
        return chunkCount;
    }

    public SourceDocument setChunkCount(int chunkCount) {
        this.chunkCount = chunkCount;
        return this;
    }

    public String getStatus() {
        return status;
    }

    public SourceDocument setStatus(String status) {
        this.status = status;
        return this;
    }

    public String getError() {
        return error;
    }

    public SourceDocument setError(String error) {
        this.error = error;
        return this;
    }

    public String getSha256() {
        return sha256;
    }

    public SourceDocument setSha256(String sha256) {
        this.sha256 = sha256;
        return this;
    }

    public UUID getCreatedBy() {
        return createdBy;
    }

    public SourceDocument setCreatedBy(UUID createdBy) {
        this.createdBy = createdBy;
        return this;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public SourceDocument setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
        return this;
    }

    /** Factory for new instances. */
    public static SourceDocument create() {
        return new SourceDocument();
    }
}
