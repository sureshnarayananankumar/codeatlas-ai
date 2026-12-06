package com.codeatlas.agents;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "agent_run_events")
public class AgentRunEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private UUID runId;
    private long seq;
    private String type;
    private String agent;
    private String tool;
    @Column(columnDefinition = "text")
    private String message;
    @Column(columnDefinition = "text")
    private String data;
    private Long durationMs;
    private Instant at;

    protected AgentRunEvent() {
    }

    public Long getId() {
        return id;
    }

    public UUID getRunId() {
        return runId;
    }

    public AgentRunEvent setRunId(UUID runId) {
        this.runId = runId;
        return this;
    }

    public long getSeq() {
        return seq;
    }

    public AgentRunEvent setSeq(long seq) {
        this.seq = seq;
        return this;
    }

    public String getType() {
        return type;
    }

    public AgentRunEvent setType(String type) {
        this.type = type;
        return this;
    }

    public String getAgent() {
        return agent;
    }

    public AgentRunEvent setAgent(String agent) {
        this.agent = agent;
        return this;
    }

    public String getTool() {
        return tool;
    }

    public AgentRunEvent setTool(String tool) {
        this.tool = tool;
        return this;
    }

    public String getMessage() {
        return message;
    }

    public AgentRunEvent setMessage(String message) {
        this.message = message;
        return this;
    }

    public String getData() {
        return data;
    }

    public AgentRunEvent setData(String data) {
        this.data = data;
        return this;
    }

    public Long getDurationMs() {
        return durationMs;
    }

    public AgentRunEvent setDurationMs(Long durationMs) {
        this.durationMs = durationMs;
        return this;
    }

    public Instant getAt() {
        return at;
    }

    public AgentRunEvent setAt(Instant at) {
        this.at = at;
        return this;
    }

    /** Factory for new instances. */
    public static AgentRunEvent create() {
        return new AgentRunEvent();
    }
}
