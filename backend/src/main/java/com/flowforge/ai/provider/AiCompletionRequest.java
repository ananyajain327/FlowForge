package com.flowforge.ai.provider;

public record AiCompletionRequest(
    String featureType,
    String systemInstruction,
    String userPrompt,
    boolean expectJson,
    double temperature
) {
}
