package com.flowforge.department;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DepartmentRepository extends JpaRepository<Department, UUID> {

    List<Department> findByOrganizationIdOrderByNameAsc(UUID organizationId);

    @Query("""
        SELECT d FROM Department d
        LEFT JOIN FETCH d.manager
        WHERE d.id = :id AND d.organization.id = :organizationId
        """)
    Optional<Department> findByIdAndOrganizationId(@Param("id") UUID id, @Param("organizationId") UUID organizationId);

    @Query(
        value = """
            SELECT d FROM Department d
            LEFT JOIN FETCH d.manager
            WHERE d.organization.id = :organizationId
              AND (:status IS NULL OR d.status = :status)
              AND (:search IS NULL OR LOWER(d.name) LIKE LOWER(CONCAT('%', :search, '%'))
                   OR LOWER(d.code) LIKE LOWER(CONCAT('%', :search, '%')))
            """,
        countQuery = """
            SELECT COUNT(d) FROM Department d
            WHERE d.organization.id = :organizationId
              AND (:status IS NULL OR d.status = :status)
              AND (:search IS NULL OR LOWER(d.name) LIKE LOWER(CONCAT('%', :search, '%'))
                   OR LOWER(d.code) LIKE LOWER(CONCAT('%', :search, '%')))
            """
    )
    Page<Department> searchDepartments(
        @Param("organizationId") UUID organizationId,
        @Param("status") DepartmentStatus status,
        @Param("search") String search,
        Pageable pageable
    );

    boolean existsByOrganizationIdAndNameIgnoreCase(UUID organizationId, String name);

    boolean existsByOrganizationIdAndCodeIgnoreCase(UUID organizationId, String code);

    boolean existsByOrganizationIdAndNameIgnoreCaseAndIdNot(UUID organizationId, String name, UUID id);

    boolean existsByOrganizationIdAndCodeIgnoreCaseAndIdNot(UUID organizationId, String code, UUID id);

    long countByOrganizationId(UUID organizationId);

    long countByOrganizationIdAndStatus(UUID organizationId, DepartmentStatus status);

    @Query("SELECT d.id FROM Department d WHERE d.organization.id = :organizationId AND d.manager.id = :managerId")
    List<UUID> findIdsByOrganizationIdAndManagerId(
        @Param("organizationId") UUID organizationId,
        @Param("managerId") UUID managerId
    );
}
