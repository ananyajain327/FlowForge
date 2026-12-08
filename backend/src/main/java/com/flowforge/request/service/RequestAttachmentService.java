package com.flowforge.request.service;

import com.flowforge.common.exception.BadRequestException;
import com.flowforge.common.exception.ResourceNotFoundException;
import com.flowforge.request.dto.AttachmentResponseDto;
import com.flowforge.request.entity.RequestAttachment;
import com.flowforge.request.entity.ServiceRequest;
import com.flowforge.request.repository.RequestAttachmentRepository;
import com.flowforge.request.repository.ServiceRequestRepository;
import com.flowforge.security.CustomUserDetails;
import com.flowforge.user.User;
import com.flowforge.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class RequestAttachmentService {

    private static final long MAX_FILE_SIZE_BYTES = 10L * 1024 * 1024; // 10 MB

    private static final Set<String> ALLOWED_EXTENSIONS = Set.of(
        "pdf", "png", "jpg", "jpeg", "webp", "txt", "csv",
        "doc", "docx", "xls", "xlsx", "ppt", "pptx"
    );

    private static final Set<String> BLOCKED_MIME_TYPES = Set.of(
        "text/html", "application/xhtml+xml", "application/javascript", "text/javascript",
        "image/svg+xml", "application/x-msdownload", "application/x-sh", "application/x-bat",
        "application/x-executable", "application/x-httpd-php"
    );

    private static final Set<String> ALLOWED_MIME_TYPES = Set.of(
        "application/pdf",
        "image/png",
        "image/jpeg",
        "image/webp",
        "text/plain",
        "text/csv",
        "application/csv",
        "application/msword",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "application/vnd.ms-excel",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "application/vnd.ms-powerpoint",
        "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "application/octet-stream"
    );

    private final RequestAttachmentRepository attachmentRepository;
    private final ServiceRequestRepository serviceRequestRepository;
    private final UserRepository userRepository;
    private final FileStorageService fileStorageService;

    @Transactional(readOnly = true)
    public List<AttachmentResponseDto> listAttachments(CustomUserDetails principal, UUID requestId) {
        ServiceRequest request = loadAuthorizedRequest(principal, requestId);
        return attachmentRepository
            .findByRequestIdAndOrganizationIdOrderByCreatedAtDesc(request.getId(), principal.getOrganizationId())
            .stream()
            .map(AttachmentResponseDto::from)
            .toList();
    }

    @Transactional
    public AttachmentResponseDto uploadAttachment(CustomUserDetails principal, UUID requestId, MultipartFile file) {
        ServiceRequest request = loadAuthorizedRequest(principal, requestId);
        if (file == null || file.isEmpty()) {
            throw new BadRequestException("Attachment file must not be empty");
        }
        if (file.getSize() > MAX_FILE_SIZE_BYTES) {
            throw new BadRequestException("Attachment exceeds maximum allowed size of 10 MB");
        }

        String sanitizedOriginal = sanitizeFilename(file.getOriginalFilename());
        String extension = extractExtension(sanitizedOriginal);
        if (!ALLOWED_EXTENSIONS.contains(extension)) {
            throw new BadRequestException("Unsupported or unsafe file extension: ." + extension);
        }

        String contentType = normalizeContentType(file.getContentType());
        if (BLOCKED_MIME_TYPES.contains(contentType) || !ALLOWED_MIME_TYPES.contains(contentType)) {
            throw new BadRequestException("Unsupported or unsafe content type: " + contentType);
        }

        User uploader = userRepository.findByIdAndOrganizationId(principal.getId(), principal.getOrganizationId())
            .orElseThrow(() -> new ResourceNotFoundException("User not found in organization"));

        String storedFilename = UUID.randomUUID() + "." + extension;
        String storageKey = principal.getOrganizationId() + "/" + request.getId() + "/" + storedFilename;

        try {
            fileStorageService.store(storageKey, file.getInputStream());
        } catch (IOException ex) {
            throw new IllegalStateException("Could not read uploaded attachment stream", ex);
        }

        RequestAttachment attachment = new RequestAttachment();
        attachment.setOrganizationId(principal.getOrganizationId());
        attachment.setRequest(request);
        attachment.setUploadedBy(uploader);
        attachment.setOriginalFilename(sanitizedOriginal);
        attachment.setStoredFilename(storedFilename);
        attachment.setContentType(contentType);
        attachment.setFileSize(file.getSize());
        attachment.setStorageKey(storageKey);

        RequestAttachment saved = attachmentRepository.save(attachment);
        return AttachmentResponseDto.from(saved);
    }

    @Transactional(readOnly = true)
    public DownloadedAttachment downloadAttachment(CustomUserDetails principal, UUID requestId, UUID attachmentId) {
        ServiceRequest request = loadAuthorizedRequest(principal, requestId);
        RequestAttachment attachment = attachmentRepository
            .findByIdAndRequestIdAndOrganizationId(attachmentId, request.getId(), principal.getOrganizationId())
            .orElseThrow(() -> new ResourceNotFoundException("Attachment not found"));
        Resource resource = fileStorageService.loadAsResource(attachment.getStorageKey());
        return new DownloadedAttachment(attachment, resource);
    }

    @Transactional
    public void deleteAttachment(CustomUserDetails principal, UUID requestId, UUID attachmentId) {
        ServiceRequest request = loadAuthorizedRequest(principal, requestId);
        RequestAttachment attachment = attachmentRepository
            .findByIdAndRequestIdAndOrganizationId(attachmentId, request.getId(), principal.getOrganizationId())
            .orElseThrow(() -> new ResourceNotFoundException("Attachment not found"));

        boolean isPrivileged = hasRole(principal, "ADMIN") || hasRole(principal, "MANAGER");
        boolean isUploader = attachment.getUploadedBy().getId().equals(principal.getId());
        if (!isPrivileged && !isUploader) {
            throw new AccessDeniedException("Only the uploader, Manager, or Admin can delete this attachment");
        }

        fileStorageService.delete(attachment.getStorageKey());
        attachmentRepository.delete(attachment);
    }

    private ServiceRequest loadAuthorizedRequest(CustomUserDetails principal, UUID requestId) {
        ServiceRequest request = serviceRequestRepository
            .findByIdAndOrganizationIdWithDetails(requestId, principal.getOrganizationId())
            .orElseThrow(() -> new ResourceNotFoundException("Request not found"));

        boolean canViewOrgWide = hasRole(principal, "ADMIN")
            || hasRole(principal, "MANAGER")
            || hasRole(principal, "APPROVER");
        boolean isRequester = request.getRequester() != null && request.getRequester().getId().equals(principal.getId());
        if (!canViewOrgWide && !isRequester) {
            throw new AccessDeniedException("You do not have access to this request's attachments");
        }
        return request;
    }

    private boolean hasRole(CustomUserDetails principal, String roleName) {
        return principal.getAuthorities().stream()
            .anyMatch(a -> ("ROLE_" + roleName).equals(a.getAuthority()));
    }

    private String sanitizeFilename(String rawFilename) {
        if (rawFilename == null || rawFilename.isBlank()) {
            throw new BadRequestException("Filename is required");
        }
        String baseName = rawFilename.replace("\\", "/");
        int slashIdx = baseName.lastIndexOf('/');
        if (slashIdx >= 0) {
            baseName = baseName.substring(slashIdx + 1);
        }
        String cleaned = baseName.replaceAll("[^a-zA-Z0-9._ -]", "_").trim();
        if (cleaned.isBlank() || cleaned.startsWith(".")) {
            throw new BadRequestException("Invalid attachment filename");
        }
        return cleaned.length() > 200 ? cleaned.substring(0, 200) : cleaned;
    }

    private String extractExtension(String filename) {
        int dotIdx = filename.lastIndexOf('.');
        if (dotIdx <= 0 || dotIdx == filename.length() - 1) {
            throw new BadRequestException("Attachment must have a valid file extension");
        }
        return filename.substring(dotIdx + 1).toLowerCase(Locale.ROOT);
    }

    private String normalizeContentType(String contentType) {
        if (contentType == null || contentType.isBlank()) {
            return "application/octet-stream";
        }
        int semicolon = contentType.indexOf(';');
        String base = semicolon >= 0 ? contentType.substring(0, semicolon) : contentType;
        return base.trim().toLowerCase(Locale.ROOT);
    }

    public record DownloadedAttachment(RequestAttachment metadata, Resource resource) {}
}
