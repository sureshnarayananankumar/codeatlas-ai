package com.codeatlas.github;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GithubConnectionRepository extends JpaRepository<GithubConnection, UUID> {

    Optional<GithubConnection> findByTenantId(UUID tenantId);
}
