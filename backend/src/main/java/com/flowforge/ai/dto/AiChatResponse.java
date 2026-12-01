package com.flowforge.ai.dto;

import com.flowforge.ai.AiMode;

import java.util.UUID;

public record AiChatResponse(
    UUID conversationId,
    String conversationTitle,
    AiMode mode,
    AiMessageDto assistantMessage,
    boolean mockMode,
    String provider,
    String model
) {
}
