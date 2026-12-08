package com.flowforge.request.dto;

import com.flowforge.request.entity.RequestAttachment;

import java.time.Instant;
import java.util.UUID;

public record AttachmentResponseDto(
    UUID id,
    UUID requestId,
    String originalFilename,
    String contentType,
    long fileSize,
    UUID uploadedById,
    String uploadedByName,
    Instant createdAt
) {
    public static AttachmentResponseDto from(RequestAttachment attachment) {
        return new AttachmentResponseDto(
            attachment.getId(),
            attachment.getRequest().getId(),
            attachment.getOriginalFilename(),
            attachment.getContentType(),
            attachment.getFileSize(),
            attachment.getUploadedBy().getId(),
            attachment.getUploadedBy().getFullName(),
            attachment.getCreatedAt()
        );
    }
}
