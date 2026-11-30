package com.flowforge.user;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<User, UUID> {

    Optional<User> findByEmailIgnoreCase(String email);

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

    boolean existsByEmailIgnoreCase(String email);

    List<User> findByOrganizationIdOrderByFullNameAsc(UUID organizationId);

    Optional<User> findByIdAndOrganizationId(UUID id, UUID organizationId);
}
