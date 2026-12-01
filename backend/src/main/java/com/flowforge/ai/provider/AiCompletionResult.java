package com.flowforge.ai.provider;

public record AiCompletionResult(
    String content,
    String provider,
    String model,
    Integer promptTokens,
    Integer completionTokens,
    Integer totalTokens,
    boolean mockMode
) {
}
