package com.codeatlas.mcp;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "mcp_servers")
public class McpServer {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    private UUID tenantId;
    private String name;
    private String description;
    private String transport;
    private String endpoint;
    private String command;
    @Column(columnDefinition = "text")
    private String tools;
    private String status = "UNKNOWN";
    private boolean builtin;
    private Instant lastCheckedAt;
    private Instant createdAt = Instant.now();

    protected McpServer() {
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public McpServer setTenantId(UUID tenantId) {
        this.tenantId = tenantId;
        return this;
    }

    public String getName() {
        return name;
    }

    public McpServer setName(String name) {
        this.name = name;
        return this;
    }

    public String getDescription() {
        return description;
    }

    public McpServer setDescription(String description) {
        this.description = description;
        return this;
    }

    public String getTransport() {
        return transport;
    }

    public McpServer setTransport(String transport) {
        this.transport = transport;
        return this;
    }

    public String getEndpoint() {
        return endpoint;
    }

    public McpServer setEndpoint(String endpoint) {
        this.endpoint = endpoint;
        return this;
    }

    public String getCommand() {
        return command;
    }

    public McpServer setCommand(String command) {
        this.command = command;
        return this;
    }

    public String getTools() {
        return tools;
    }

    public McpServer setTools(String tools) {
        this.tools = tools;
        return this;
    }

    public String getStatus() {
        return status;
    }

    public McpServer setStatus(String status) {
        this.status = status;
        return this;
    }

    public boolean isBuiltin() {
        return builtin;
    }

    public McpServer setBuiltin(boolean builtin) {
        this.builtin = builtin;
        return this;
    }

    public Instant getLastCheckedAt() {
        return lastCheckedAt;
    }

    public McpServer setLastCheckedAt(Instant lastCheckedAt) {
        this.lastCheckedAt = lastCheckedAt;
        return this;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public McpServer setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
        return this;
    }

    /** Factory for new instances. */
    public static McpServer create() {
        return new McpServer();
    }
}
