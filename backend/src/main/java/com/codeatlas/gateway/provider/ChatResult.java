package com.codeatlas.gateway.provider;

public record ChatResult(String text, long inputTokens, long outputTokens, String model, boolean usageEstimated) {
}
