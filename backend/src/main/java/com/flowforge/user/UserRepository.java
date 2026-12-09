package com.flowforge.user;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<User, UUID> {

    Optional<User> findByEmailIgnoreCase(String email);

    long countByRoles_Name(RoleName name);

    @Query("""
        SELECT DISTINCT u FROM User u
        JOIN FETCH u.organization
        LEFT JOIN FETCH u.department
        LEFT JOIN FETCH u.roles
        WHERE LOWER(u.email) = LOWER(:email)
        """)
    Optional<User> findByEmailWithDetails(@Param("email") String email);

    @Query("""
        SELECT DISTINCT u FROM User u
        JOIN FETCH u.organization
        LEFT JOIN FETCH u.department
        LEFT JOIN FETCH u.roles
        WHERE u.id = :id
        """)
    Optional<User> findByIdWithDetails(@Param("id") UUID id);

    @Query("""
        SELECT DISTINCT u FROM User u
        JOIN FETCH u.organization
        LEFT JOIN FETCH u.department
        LEFT JOIN FETCH u.roles
        WHERE u.id = :id AND u.organization.id = :organizationId
        """)
    Optional<User> findByIdAndOrganizationIdWithDetails(
        @Param("id") UUID id,
        @Param("organizationId") UUID organizationId
    );

    @Query("""
        SELECT DISTINCT u FROM User u
        JOIN FETCH u.organization
        LEFT JOIN FETCH u.department
        LEFT JOIN FETCH u.roles
        WHERE u.id IN :ids
        """)
    List<User> findAllByIdInWithDetails(@Param("ids") Collection<UUID> ids);

    @Query(
        value = """
            SELECT u.id FROM User u
            LEFT JOIN u.department d
            WHERE u.organization.id = :organizationId
              AND (:active IS NULL OR u.active = :active)
              AND (:departmentId IS NULL OR d.id = :departmentId)
              AND (:restrictDepartments = false OR d.id IN :allowedDepartmentIds)
              AND (:roleName IS NULL OR EXISTS (
                    SELECT 1 FROM User ru JOIN ru.roles rr
                    WHERE ru.id = u.id AND rr.name = :roleName))
              AND (:search IS NULL OR LOWER(u.fullName) LIKE LOWER(CONCAT('%', :search, '%'))
                   OR LOWER(u.email) LIKE LOWER(CONCAT('%', :search, '%')))
            """,
        countQuery = """
            SELECT COUNT(u.id) FROM User u
            LEFT JOIN u.department d
            WHERE u.organization.id = :organizationId
              AND (:active IS NULL OR u.active = :active)
              AND (:departmentId IS NULL OR d.id = :departmentId)
              AND (:restrictDepartments = false OR d.id IN :allowedDepartmentIds)
              AND (:roleName IS NULL OR EXISTS (
                    SELECT 1 FROM User ru JOIN ru.roles rr
                    WHERE ru.id = u.id AND rr.name = :roleName))
              AND (:search IS NULL OR LOWER(u.fullName) LIKE LOWER(CONCAT('%', :search, '%'))
                   OR LOWER(u.email) LIKE LOWER(CONCAT('%', :search, '%')))
            """
    )
    Page<UUID> findFilteredUserIds(
        @Param("organizationId") UUID organizationId,
        @Param("active") Boolean active,
        @Param("departmentId") UUID departmentId,
        @Param("restrictDepartments") boolean restrictDepartments,
        @Param("allowedDepartmentIds") Collection<UUID> allowedDepartmentIds,
        @Param("roleName") RoleName roleName,
        @Param("search") String search,
        Pageable pageable
    );

    @Query("""
        SELECT DISTINCT u FROM User u
        JOIN FETCH u.organization
        LEFT JOIN FETCH u.department
        LEFT JOIN FETCH u.roles
        WHERE u.organization.id = :organizationId AND u.department.id = :departmentId
        ORDER BY u.fullName ASC
        """)
    List<User> findByOrganizationIdAndDepartmentIdWithDetails(
        @Param("organizationId") UUID organizationId,
        @Param("departmentId") UUID departmentId
    );

    boolean existsByEmailIgnoreCase(String email);

    List<User> findByOrganizationIdOrderByFullNameAsc(UUID organizationId);

    Optional<User> findByIdAndOrganizationId(UUID id, UUID organizationId);

    long countByOrganizationId(UUID organizationId);

    long countByOrganizationIdAndActive(UUID organizationId, boolean active);

    long countByOrganizationIdAndDepartmentId(UUID organizationId, UUID departmentId);

    long countByOrganizationIdAndDepartmentIdAndActive(UUID organizationId, UUID departmentId, boolean active);

    @Query("""
        SELECT COALESCE(d.name, 'Unassigned'), COUNT(u)
        FROM User u
        LEFT JOIN u.department d
        WHERE u.organization.id = :organizationId
        GROUP BY d.id, d.name
        ORDER BY COUNT(u) DESC
        """)
    List<Object[]> countUsersByDepartment(@Param("organizationId") UUID organizationId);

    @Query("""
        SELECT d.id, COUNT(u)
        FROM User u
        JOIN u.department d
        WHERE u.organization.id = :organizationId
        GROUP BY d.id
        """)
    List<Object[]> countUsersGroupedByDepartmentId(@Param("organizationId") UUID organizationId);

    @Query("""
        SELECT r.name, COUNT(DISTINCT u.id)
        FROM User u
        JOIN u.roles r
        WHERE u.organization.id = :organizationId
        GROUP BY r.name
        ORDER BY r.name ASC
        """)
    List<Object[]> countUsersByRole(@Param("organizationId") UUID organizationId);

    @Query("""
        SELECT COUNT(DISTINCT u.id)
        FROM User u
        JOIN u.roles r
        WHERE u.organization.id = :organizationId
          AND u.active = true
          AND r.name = :roleName
        """)
    long countActiveUsersByOrganizationIdAndRoleName(
        @Param("organizationId") UUID organizationId,
        @Param("roleName") RoleName roleName
    );

    @Query("""
        SELECT DISTINCT u FROM User u
        JOIN u.roles r
        WHERE u.organization.id = :organizationId
          AND u.active = true
          AND r.name = :roleName
        ORDER BY u.fullName ASC
        """)
    List<User> findActiveUsersByOrganizationIdAndRoleName(
        @Param("organizationId") UUID organizationId,
        @Param("roleName") RoleName roleName
    );

    @Query("""
        SELECT DISTINCT u FROM User u
        LEFT JOIN u.department d
        WHERE u.organization.id = :organizationId
          AND u.active = true
          AND (:excludeUserId IS NULL OR u.id <> :excludeUserId)
          AND (:departmentId IS NULL OR d.id = :departmentId)
          AND (:requiredRole IS NULL OR EXISTS (
                SELECT 1 FROM User ru JOIN ru.roles rr
                WHERE ru.id = u.id AND (rr.name = :requiredRole OR rr.name = com.flowforge.user.RoleName.ADMIN)
          ))
        ORDER BY u.fullName ASC
        """)
    List<User> findActiveDelegationCandidates(
        @Param("organizationId") UUID organizationId,
        @Param("requiredRole") RoleName requiredRole,
        @Param("departmentId") UUID departmentId,
        @Param("excludeUserId") UUID excludeUserId
    );
}

