package com.codeatlas.documents;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SourceDocumentRepository extends JpaRepository<SourceDocument, UUID> {

    List<SourceDocument> findByTenantIdAndKindOrderByCreatedAtDesc(UUID tenantId, String kind);

    Optional<SourceDocument> findByIdAndTenantId(UUID id, UUID tenantId);

    Optional<SourceDocument> findByTenantIdAndSha256AndCollection(UUID tenantId, String sha256, String collection);

    List<SourceDocument> findByTenantIdAndRepositoryId(UUID tenantId, UUID repositoryId);

    long countByTenantId(UUID tenantId);
}
