package com.codeatlas.agents;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ApprovalRepository extends JpaRepository<Approval, UUID> {

    List<Approval> findByTenantIdAndStatusOrderByCreatedAtDesc(UUID tenantId, String status);

    List<Approval> findByRunIdOrderByCreatedAtAsc(UUID runId);

    Optional<Approval> findByIdAndTenantId(UUID id, UUID tenantId);
}
