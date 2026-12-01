package com.flowforge.notification.repository;

import com.flowforge.notification.EmailDeliveryStatus;
import com.flowforge.notification.entity.EmailDeliveryJob;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EmailDeliveryJobRepository extends JpaRepository<EmailDeliveryJob, UUID> {

    boolean existsByDedupKey(String dedupKey);

    Optional<EmailDeliveryJob> findByIdAndOrganizationId(UUID id, UUID organizationId);

    long countByOrganizationIdAndStatus(UUID organizationId, EmailDeliveryStatus status);

    Page<EmailDeliveryJob> findByOrganizationIdAndStatusOrderByCreatedAtDesc(
        UUID organizationId,
        EmailDeliveryStatus status,
        Pageable pageable
    );

    @Query("""
        SELECT e FROM EmailDeliveryJob e
        WHERE e.status = com.flowforge.notification.EmailDeliveryStatus.PENDING
           OR (e.status = com.flowforge.notification.EmailDeliveryStatus.RETRYING
               AND (e.nextRetryAt IS NULL OR e.nextRetryAt <= :now))
        ORDER BY e.createdAt ASC
        """)
    List<EmailDeliveryJob> findDueJobs(@Param("now") Instant now, Pageable pageable);
}
