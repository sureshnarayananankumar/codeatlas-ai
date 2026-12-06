package com.codeatlas.code;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CodeRepositoryRepository extends JpaRepository<CodeRepository, UUID> {

    List<CodeRepository> findByTenantIdOrderByCreatedAtDesc(UUID tenantId);

    Optional<CodeRepository> findByIdAndTenantId(UUID id, UUID tenantId);

    Optional<CodeRepository> findByTenantIdAndFullName(UUID tenantId, String fullName);
}
