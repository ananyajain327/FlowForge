package com.flowforge.user;

import com.flowforge.common.constants.AppConstants;
import com.flowforge.common.response.ApiResponse;
import com.flowforge.security.CustomUserDetails;
import com.flowforge.user.dto.UpdateProfileRequest;
import com.flowforge.user.dto.UserProfileResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(AppConstants.API_V1_PREFIX + "/users")
@RequiredArgsConstructor
@Tag(name = "User Profile", description = "Authenticated user profile endpoints")
public class UserProfileController {

    private final UserProfileService userProfileService;

    @GetMapping("/me")
    @Operation(summary = "Get current authenticated user's profile")
    public ResponseEntity<ApiResponse<UserProfileResponse>> getCurrentUser(
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok("Profile fetched successfully", userProfileService.getProfile(principal.getId()))
        );
    }

    @PutMapping("/me")
    @Operation(summary = "Update permitted profile fields for current authenticated user")
    public ResponseEntity<ApiResponse<UserProfileResponse>> updateCurrentUser(
        @AuthenticationPrincipal CustomUserDetails principal,
        @Valid @RequestBody UpdateProfileRequest request
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok("Profile updated successfully", userProfileService.updateProfile(principal.getId(), request))
        );
    }
}
