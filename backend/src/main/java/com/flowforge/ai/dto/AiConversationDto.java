package com.flowforge.ai.dto;

import com.flowforge.ai.AiMode;
import com.flowforge.ai.entity.AiConversation;

import java.time.Instant;
import java.util.UUID;

public record AiConversationDto(
    UUID id,
    String title,
    AiMode mode,
    String contextEntityType,
    UUID contextEntityId,
    Instant createdAt,
    Instant updatedAt
) {
    public static AiConversationDto from(AiConversation c) {
        return new AiConversationDto(
            c.getId(),
            c.getTitle(),
            c.getMode(),
            c.getContextEntityType(),
            c.getContextEntityId(),
            c.getCreatedAt(),
            c.getUpdatedAt()
        );
    }
}
