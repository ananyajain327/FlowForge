package com.flowforge.ai.dto;

import com.flowforge.ai.AiSenderRole;
import com.flowforge.ai.entity.AiMessage;

import java.time.Instant;
import java.util.UUID;

public record AiMessageDto(
    UUID id,
    UUID conversationId,
    AiSenderRole senderRole,
    String content,
    String structuredPayloadJson,
    boolean mock,
    Instant createdAt
) {
    public static AiMessageDto from(AiMessage m) {
        return new AiMessageDto(
            m.getId(),
            m.getConversation().getId(),
            m.getSenderRole(),
            m.getContent(),
            m.getStructuredPayloadJson(),
            m.isMock(),
            m.getCreatedAt()
        );
    }
}
