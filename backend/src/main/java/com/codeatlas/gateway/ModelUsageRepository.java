package com.codeatlas.gateway;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ModelUsageRepository extends JpaRepository<ModelUsage, UUID> {

    List<ModelUsage> findByTenantIdAndCreatedAtAfterOrderByCreatedAtAsc(UUID tenantId, Instant after);

    long countByTenantIdAndUserIdAndCreatedAtAfter(UUID tenantId, UUID userId, Instant after);

    @Query("select coalesce(sum(u.inputTokens + u.outputTokens), 0) from ModelUsage u where u.tenantId = :tenantId and u.createdAt >= :after")
    long tokensSince(@Param("tenantId") UUID tenantId, @Param("after") Instant after);

    List<ModelUsage> findTop50ByTenantIdOrderByCreatedAtDesc(UUID tenantId);
}
