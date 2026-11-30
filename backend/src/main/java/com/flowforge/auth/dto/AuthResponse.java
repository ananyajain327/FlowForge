package com.flowforge.auth.dto;

import com.flowforge.user.dto.UserProfileResponse;

import java.time.Instant;

public record AuthResponse(
    String accessToken,
    String tokenType,
    long expiresInMs,
    Instant expiresAt,
    UserProfileResponse user
) {
}
