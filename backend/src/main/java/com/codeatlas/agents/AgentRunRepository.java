package com.codeatlas.agents;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AgentRunRepository extends JpaRepository<AgentRun, UUID> {

    List<AgentRun> findTop100ByTenantIdOrderByStartedAtDesc(UUID tenantId);

    Optional<AgentRun> findByIdAndTenantId(UUID id, UUID tenantId);

    Optional<AgentRun> findByTenantIdAndUserIdAndIdempotencyKey(UUID tenantId, UUID userId, String idempotencyKey);

    long countByTenantIdAndStatus(UUID tenantId, String status);

    long countByTenantIdAndUserIdAndStartedAtAfter(UUID tenantId, UUID userId, Instant after);

    List<AgentRun> findByTenantIdAndStartedAtAfter(UUID tenantId, Instant after);

    List<AgentRun> findByStatusIn(List<String> statuses);
}
