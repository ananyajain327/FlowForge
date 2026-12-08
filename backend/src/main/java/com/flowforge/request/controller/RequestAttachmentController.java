package com.flowforge.request.controller;

import com.flowforge.common.constants.AppConstants;
import com.flowforge.common.response.ApiResponse;
import com.flowforge.request.dto.AttachmentResponseDto;
import com.flowforge.request.service.RequestAttachmentService;
import com.flowforge.security.CustomUserDetails;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping(AppConstants.API_V1_PREFIX + "/requests/{requestId}/attachments")
@RequiredArgsConstructor
@Tag(name = "Request Attachments", description = "Secure document attachments for workflow requests")
public class RequestAttachmentController {

    private final RequestAttachmentService attachmentService;

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'APPROVER', 'REQUESTER')")
    @Operation(summary = "List attachments for a request")
    public ResponseEntity<ApiResponse<List<AttachmentResponseDto>>> listAttachments(
        @PathVariable UUID requestId,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            "Attachments fetched successfully",
            attachmentService.listAttachments(principal, requestId)
        ));
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'APPROVER', 'REQUESTER')")
    @Operation(summary = "Upload a secure attachment to a request")
    public ResponseEntity<ApiResponse<AttachmentResponseDto>> uploadAttachment(
        @PathVariable UUID requestId,
        @RequestParam("file") MultipartFile file,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        AttachmentResponseDto uploaded = attachmentService.uploadAttachment(principal, requestId, file);
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(ApiResponse.ok("Attachment uploaded successfully", uploaded));
    }

    @GetMapping("/{attachmentId}/download")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'APPROVER', 'REQUESTER')")
    @Operation(summary = "Download an attachment securely with authorization checks")
    public ResponseEntity<Resource> downloadAttachment(
        @PathVariable UUID requestId,
        @PathVariable UUID attachmentId,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        RequestAttachmentService.DownloadedAttachment downloaded =
            attachmentService.downloadAttachment(principal, requestId, attachmentId);

        ContentDisposition disposition = ContentDisposition.attachment()
            .filename(downloaded.metadata().getOriginalFilename(), StandardCharsets.UTF_8)
            .build();

        return ResponseEntity.ok()
            .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
            .header("X-Content-Type-Options", "nosniff")
            .contentType(MediaType.parseMediaType(downloaded.metadata().getContentType()))
            .contentLength(downloaded.metadata().getFileSize())
            .body(downloaded.resource());
    }

    @DeleteMapping("/{attachmentId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'APPROVER', 'REQUESTER')")
    @Operation(summary = "Delete an attachment")
    public ResponseEntity<ApiResponse<Void>> deleteAttachment(
        @PathVariable UUID requestId,
        @PathVariable UUID attachmentId,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        attachmentService.deleteAttachment(principal, requestId, attachmentId);
        return ResponseEntity.ok(ApiResponse.ok("Attachment deleted successfully", null));
    }
}
