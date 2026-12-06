package com.codeatlas.rag;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "messages")
public class ChatMessage {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    private UUID conversationId;
    private String role;
    @Column(columnDefinition = "text")
    private String content;
    @Column(columnDefinition = "text")
    private String citations;
    private String provider;
    private String model;
    private Long inputTokens;
    private Long outputTokens;
    private Long latencyMs;
    private Instant createdAt = Instant.now();

    protected ChatMessage() {
    }

    public UUID getId() {
        return id;
    }

    public UUID getConversationId() {
        return conversationId;
    }

    public ChatMessage setConversationId(UUID conversationId) {
        this.conversationId = conversationId;
        return this;
    }

    public String getRole() {
        return role;
    }

    public ChatMessage setRole(String role) {
        this.role = role;
        return this;
    }

    public String getContent() {
        return content;
    }

    public ChatMessage setContent(String content) {
        this.content = content;
        return this;
    }

    public String getCitations() {
        return citations;
    }

    public ChatMessage setCitations(String citations) {
        this.citations = citations;
        return this;
    }

    public String getProvider() {
        return provider;
    }

    public ChatMessage setProvider(String provider) {
        this.provider = provider;
        return this;
    }

    public String getModel() {
        return model;
    }

    public ChatMessage setModel(String model) {
        this.model = model;
        return this;
    }

    public Long getInputTokens() {
        return inputTokens;
    }

    public ChatMessage setInputTokens(Long inputTokens) {
        this.inputTokens = inputTokens;
        return this;
    }

    public Long getOutputTokens() {
        return outputTokens;
    }

    public ChatMessage setOutputTokens(Long outputTokens) {
        this.outputTokens = outputTokens;
        return this;
    }

    public Long getLatencyMs() {
        return latencyMs;
    }

    public ChatMessage setLatencyMs(Long latencyMs) {
        this.latencyMs = latencyMs;
        return this;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public ChatMessage setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
        return this;
    }

    /** Factory for new instances. */
    public static ChatMessage create() {
        return new ChatMessage();
    }
}
