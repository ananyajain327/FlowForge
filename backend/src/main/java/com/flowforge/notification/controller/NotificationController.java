package com.flowforge.notification.controller;

import com.flowforge.common.constants.AppConstants;
import com.flowforge.common.response.ApiResponse;
import com.flowforge.common.util.PaginationUtils;
import com.flowforge.notification.NotificationType;
import com.flowforge.notification.dto.NotificationResponse;
import com.flowforge.notification.dto.NotificationUnreadCountResponse;
import com.flowforge.notification.service.NotificationService;
import com.flowforge.notification.service.NotificationSseService;
import com.flowforge.security.CustomUserDetails;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping(AppConstants.API_V1_PREFIX + "/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private static final Map<String, String> ALLOWED_SORT_FIELDS = Map.of(
        "createdAt", "createdAt",
        "priority", "priority",
        "read", "read"
    );

    private final NotificationService notificationService;
    private final NotificationSseService notificationSseService;

    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamNotifications(@AuthenticationPrincipal CustomUserDetails principal) {
        return notificationSseService.subscribe(principal.getId());
    }

    @GetMapping
    public ResponseEntity<ApiResponse<Page<NotificationResponse>>> listNotifications(
        @AuthenticationPrincipal CustomUserDetails principal,
        @RequestParam(required = false) Boolean unreadOnly,
        @RequestParam(required = false) NotificationType type,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
        @RequestParam(required = false) String search,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size,
        @RequestParam(defaultValue = "createdAt") String sortBy,
        @RequestParam(defaultValue = "desc") String sortDir
    ) {
        Pageable pageable = PaginationUtils.buildPageable(
            page, size, sortBy, sortDir, ALLOWED_SORT_FIELDS, "createdAt", Sort.Direction.DESC
        );
        Page<NotificationResponse> result = notificationService.listNotifications(
            principal.getOrganizationId(),
            principal.getId(),
            unreadOnly,
            type,
            from,
            to,
            PaginationUtils.normalizeSearch(search),
            pageable
        );
        return ResponseEntity.ok(ApiResponse.ok("Notifications retrieved", result));
    }

    @GetMapping("/unread-count")
    public ResponseEntity<ApiResponse<NotificationUnreadCountResponse>> getUnreadCount(
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            "Unread notification count retrieved",
            notificationService.getUnreadCount(principal.getOrganizationId(), principal.getId())
        ));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<NotificationResponse>> getNotification(
        @AuthenticationPrincipal CustomUserDetails principal,
        @PathVariable UUID id
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            "Notification retrieved",
            notificationService.getNotification(id, principal.getOrganizationId(), principal.getId())
        ));
    }

    @PatchMapping("/{id}/read")
    public ResponseEntity<ApiResponse<NotificationResponse>> markRead(
        @AuthenticationPrincipal CustomUserDetails principal,
        @PathVariable UUID id
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            "Notification marked as read",
            notificationService.markRead(id, principal.getOrganizationId(), principal.getId())
        ));
    }

    @PatchMapping("/{id}/unread")
    public ResponseEntity<ApiResponse<NotificationResponse>> markUnread(
        @AuthenticationPrincipal CustomUserDetails principal,
        @PathVariable UUID id
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            "Notification marked as unread",
            notificationService.markUnread(id, principal.getOrganizationId(), principal.getId())
        ));
    }

    @PatchMapping("/read-all")
    public ResponseEntity<ApiResponse<Map<String, Integer>>> markAllRead(
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        int updated = notificationService.markAllRead(principal.getOrganizationId(), principal.getId());
        return ResponseEntity.ok(ApiResponse.ok("All notifications marked as read", Map.of("updated", updated)));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<Void>> deleteNotification(
        @AuthenticationPrincipal CustomUserDetails principal,
        @PathVariable UUID id
    ) {
        notificationService.deleteNotification(id, principal.getOrganizationId(), principal.getId());
        return ResponseEntity.ok(ApiResponse.ok("Notification deleted", null));
    }
}
