package com.codeatlas.gateway;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProviderConfigRepository extends JpaRepository<ProviderConfig, UUID> {

    List<ProviderConfig> findByTenantIdOrderByPriorityAsc(UUID tenantId);

    Optional<ProviderConfig> findByTenantIdAndProvider(UUID tenantId, String provider);
}
