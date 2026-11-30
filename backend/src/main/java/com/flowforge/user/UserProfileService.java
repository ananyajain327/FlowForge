package com.flowforge.user;

import com.flowforge.common.exception.ResourceNotFoundException;
import com.flowforge.user.dto.UpdateProfileRequest;
import com.flowforge.user.dto.UserProfileResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class UserProfileService {

    private final UserRepository userRepository;

    @Transactional(readOnly = true)
    public UserProfileResponse getProfile(UUID userId) {
        User user = userRepository.findByIdWithDetails(userId)
            .orElseThrow(() -> new ResourceNotFoundException("Authenticated user profile not found"));
        return toResponse(user);
    }

    @Transactional
    public UserProfileResponse updateProfile(UUID userId, UpdateProfileRequest request) {
        User user = userRepository.findByIdWithDetails(userId)
            .orElseThrow(() -> new ResourceNotFoundException("Authenticated user profile not found"));
        user.setFullName(request.fullName().trim());
        User saved = userRepository.save(user);
        return toResponse(saved);
    }

    public static UserProfileResponse toResponse(User user) {
        return new UserProfileResponse(
            user.getId(),
            user.getFullName(),
            user.getEmail(),
            user.getOrganization().getId(),
            user.getOrganization().getName(),
            user.getDepartment() != null ? user.getDepartment().getId() : null,
            user.getDepartment() != null ? user.getDepartment().getName() : null,
            user.getRoles().stream()
                .map(role -> role.getName().name())
                .collect(Collectors.toUnmodifiableSet()),
            user.isActive(),
            user.getCreatedAt()
        );
    }
}
