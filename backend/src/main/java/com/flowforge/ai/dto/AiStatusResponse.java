package com.flowforge.ai.dto;

public record AiStatusResponse(
    boolean enabled,
    String provider,
    String model,
    boolean apiKeyConfigured,
    boolean mockModeActive,
    int rateLimitPerMinute
) {
}
