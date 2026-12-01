package com.flowforge.ai.repository;

import com.flowforge.ai.entity.AiMessage;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface AiMessageRepository extends JpaRepository<AiMessage, UUID> {

    Page<AiMessage> findByConversationIdAndOrganizationIdOrderByCreatedAtAsc(
        UUID conversationId,
        UUID organizationId,
        Pageable pageable
    );

    List<AiMessage> findTop10ByConversationIdOrderByCreatedAtDesc(UUID conversationId);
}
