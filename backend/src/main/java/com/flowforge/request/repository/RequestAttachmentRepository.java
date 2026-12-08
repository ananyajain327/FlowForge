package com.flowforge.request.repository;

import com.flowforge.request.entity.RequestAttachment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RequestAttachmentRepository extends JpaRepository<RequestAttachment, UUID> {

    List<RequestAttachment> findByRequestIdAndOrganizationIdOrderByCreatedAtDesc(UUID requestId, UUID organizationId);

    Optional<RequestAttachment> findByIdAndRequestIdAndOrganizationId(UUID id, UUID requestId, UUID organizationId);
}
