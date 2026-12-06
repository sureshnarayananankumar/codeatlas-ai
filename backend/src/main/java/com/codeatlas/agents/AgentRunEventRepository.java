package com.codeatlas.agents;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AgentRunEventRepository extends JpaRepository<AgentRunEvent, Long> {

    List<AgentRunEvent> findByRunIdOrderBySeqAsc(UUID runId);
}
