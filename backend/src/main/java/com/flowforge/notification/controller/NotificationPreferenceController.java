package com.flowforge.notification.controller;

import com.flowforge.common.constants.AppConstants;
import com.flowforge.common.response.ApiResponse;
import com.flowforge.notification.dto.NotificationPreferenceResponse;
import com.flowforge.notification.dto.UpdateNotificationPreferenceRequest;
import com.flowforge.notification.service.NotificationPreferenceService;
import com.flowforge.security.CustomUserDetails;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(AppConstants.API_V1_PREFIX + "/notification-preferences")
@RequiredArgsConstructor
public class NotificationPreferenceController {

    private final NotificationPreferenceService preferenceService;

    @GetMapping
    public ResponseEntity<ApiResponse<NotificationPreferenceResponse>> getPreferences(
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            "Notification preferences retrieved",
            preferenceService.getPreferences(principal.getOrganizationId(), principal.getId())
        ));
    }

    @PutMapping
    public ResponseEntity<ApiResponse<NotificationPreferenceResponse>> updatePreferences(
        @AuthenticationPrincipal CustomUserDetails principal,
        @RequestBody UpdateNotificationPreferenceRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            "Notification preferences updated",
            preferenceService.updatePreferences(principal.getOrganizationId(), principal.getId(), request)
        ));
    }
}
