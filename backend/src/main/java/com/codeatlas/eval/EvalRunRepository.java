package com.codeatlas.eval;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EvalRunRepository extends JpaRepository<EvalRun, UUID> {

    List<EvalRun> findTop20ByTenantIdOrderByStartedAtDesc(UUID tenantId);

    Optional<EvalRun> findByIdAndTenantId(UUID id, UUID tenantId);
}
