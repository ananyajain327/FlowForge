package com.flowforge.ai.dto;

import com.flowforge.ai.AiMode;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record AiChatRequest(
    UUID conversationId,
    AiMode mode,
    @NotBlank(message = "Message is required")
    @Size(min = 1, max = 4000, message = "Message must be between 1 and 4000 characters")
    String message,
    String contextEntityType,
    UUID contextEntityId
) {
}
