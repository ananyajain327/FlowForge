package com.flowforge.ai.repository;

import com.flowforge.ai.entity.AiConversation;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface AiConversationRepository extends JpaRepository<AiConversation, UUID> {

    Page<AiConversation> findByOrganizationIdAndUserIdOrderByUpdatedAtDesc(
        UUID organizationId,
        UUID userId,
        Pageable pageable
    );

    Optional<AiConversation> findByIdAndOrganizationIdAndUserId(
        UUID id,
        UUID organizationId,
        UUID userId
    );
}
