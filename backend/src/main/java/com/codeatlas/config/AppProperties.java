package com.codeatlas.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "codeatlas")
public record AppProperties(Security security, Demo demo, Providers providers, Integrations integrations, Agents agents) {

    public record Security(String jwtSecret, String encryptionKey, int accessTokenMinutes, int refreshTokenHours,
                           String corsOrigins, int rateLimitPerMinute, int demoRateLimitPerMinute, int anonymousRateLimitPerMinute,
                           String allowedPrivateHosts) {
    }

    public record Demo(boolean enabled, String adminEmail, String adminPassword, String demoEmail, String demoPassword,
                       int dailyAgentRuns, int dailyLlmCalls) {
    }

    public record Providers(String geminiApiKey, String geminiChatModel, String geminiEmbeddingModel, String openaiApiKey,
                            String anthropicApiKey, String openrouterApiKey, String ollamaBaseUrl, String awsAccessKeyId,
                            String awsSecretAccessKey, String awsRegion, int requestTimeoutSeconds) {
    }

    public record Integrations(boolean redisEnabled, boolean kafkaEnabled, String opensearchUrl) {
    }

    public record Agents(int maxSteps, int maxToolCalls, int maxDepth, long maxTokens, int timeoutSeconds,
                         int approvalTimeoutSeconds, int maxConcurrentRunsPerTenant) {
    }
}
