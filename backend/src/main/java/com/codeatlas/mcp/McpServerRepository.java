package com.codeatlas.mcp;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface McpServerRepository extends JpaRepository<McpServer, UUID> {

    List<McpServer> findByTenantIdOrderByNameAsc(UUID tenantId);

    Optional<McpServer> findByIdAndTenantId(UUID id, UUID tenantId);

    Optional<McpServer> findByTenantIdAndName(UUID tenantId, String name);
}
