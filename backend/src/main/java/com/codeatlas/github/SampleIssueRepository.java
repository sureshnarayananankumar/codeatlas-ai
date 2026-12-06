package com.codeatlas.github;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SampleIssueRepository extends JpaRepository<SampleIssue, UUID> {

    List<SampleIssue> findByTenantIdOrderByNumberAsc(UUID tenantId);

    Optional<SampleIssue> findByTenantIdAndRepoAndNumber(UUID tenantId, String repo, int number);

    List<SampleIssue> findByTenantIdAndRepo(UUID tenantId, String repo);
}
