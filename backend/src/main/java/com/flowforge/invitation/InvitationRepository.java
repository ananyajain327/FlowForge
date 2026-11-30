package com.flowforge.invitation;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface InvitationRepository extends JpaRepository<Invitation, UUID> {

    @Query("""
        SELECT i FROM Invitation i
        JOIN FETCH i.organization
        LEFT JOIN FETCH i.department
        JOIN FETCH i.role
        JOIN FETCH i.invitedBy
        WHERE i.tokenHash = :tokenHash
        """)
    Optional<Invitation> findByTokenHashWithDetails(@Param("tokenHash") String tokenHash);

    @Query("""
        SELECT i FROM Invitation i
        JOIN FETCH i.organization
        LEFT JOIN FETCH i.department
        JOIN FETCH i.role
        JOIN FETCH i.invitedBy
        WHERE i.id = :id AND i.organization.id = :organizationId
        """)
    Optional<Invitation> findByIdAndOrganizationIdWithDetails(
        @Param("id") UUID id,
        @Param("organizationId") UUID organizationId
    );

    @Query(
        value = """
            SELECT i FROM Invitation i
            JOIN FETCH i.organization
            LEFT JOIN FETCH i.department
            JOIN FETCH i.role
            JOIN FETCH i.invitedBy
            WHERE i.organization.id = :organizationId
              AND (:status IS NULL OR i.status = :status)
              AND (:search IS NULL OR LOWER(i.email) LIKE LOWER(CONCAT('%', :search, '%')))
            """,
        countQuery = """
            SELECT COUNT(i) FROM Invitation i
            WHERE i.organization.id = :organizationId
              AND (:status IS NULL OR i.status = :status)
              AND (:search IS NULL OR LOWER(i.email) LIKE LOWER(CONCAT('%', :search, '%')))
            """
    )
    Page<Invitation> searchInvitations(
        @Param("organizationId") UUID organizationId,
        @Param("status") InvitationStatus status,
        @Param("search") String search,
        Pageable pageable
    );

    boolean existsByOrganizationIdAndEmailIgnoreCaseAndStatus(
        UUID organizationId,
        String email,
        InvitationStatus status
    );

    long countByOrganizationIdAndStatus(UUID organizationId, InvitationStatus status);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
        "UPDATE Invitation i " +
        "SET i.status = com.flowforge.invitation.InvitationStatus.EXPIRED " +
        "WHERE i.organization.id = :organizationId " +
        "AND i.status = com.flowforge.invitation.InvitationStatus.PENDING " +
        "AND i.expiresAt <= :now"
    )
    int markExpiredInvitations(@Param("organizationId") UUID organizationId, @Param("now") Instant now);
}
