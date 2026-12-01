package com.flowforge.notification.repository;

import com.flowforge.notification.entity.NotificationPreference;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface NotificationPreferenceRepository extends JpaRepository<NotificationPreference, UUID> {

    Optional<NotificationPreference> findByOrganizationIdAndUserId(UUID organizationId, UUID userId);
}
