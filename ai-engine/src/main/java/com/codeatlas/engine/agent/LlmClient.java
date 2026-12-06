package com.codeatlas.engine.agent;

import java.util.List;

/** Abstraction over the model gateway so agents are provider-agnostic and testable. */
public interface LlmClient {

    record Message(String role, String content) {
    }

    record Request(String system, List<Message> messages, double temperature, int maxTokens, boolean json) {
        public static Request of(String system, String user) {
            return new Request(system, List.of(new Message("user", user)), 0.2, 1024, false);
        }

        public Request asJson() {
            return new Request(system, messages, temperature, maxTokens, true);
        }
    }

    record Response(String text, long inputTokens, long outputTokens, String provider, String model, long latencyMs) {
    }

    Response chat(Request request);

    /** Whether a real model is configured; when false agents use deterministic fallbacks. */
    default boolean available() {
        return true;
    }
}
