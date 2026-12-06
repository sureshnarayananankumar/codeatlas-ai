package com.codeatlas.engine.agent;

import java.time.Instant;
import java.util.Map;

/** One observable event of a workflow run; streamed to the UI and persisted as the execution trace. */
public record RunEvent(String runId, long seq, Instant at, Type type, String agent, String tool, String message,
                       Map<String, Object> data, Long durationMs) {

    public enum Type {
        RUN_STARTED, PLAN_CREATED, AGENT_STARTED, LLM_CALL, TOOL_CALLED, TOOL_RESULT, RETRIEVAL, APPROVAL_REQUESTED,
        APPROVAL_DECIDED, RETRY, FALLBACK, VERIFICATION, AGENT_COMPLETED, AGENT_FAILED, RUN_COMPLETED, RUN_FAILED
    }
}
