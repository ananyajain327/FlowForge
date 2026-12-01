package com.flowforge.ai.repository;

import com.flowforge.ai.entity.AiUsageLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface AiUsageLogRepository extends JpaRepository<AiUsageLog, UUID> {

    Page<AiUsageLog> findByOrganizationIdOrderByCreatedAtDesc(UUID organizationId, Pageable pageable);

    long countByOrganizationId(UUID organizationId);

    long countByOrganizationIdAndSuccessFalse(UUID organizationId);

    @Query("""
        SELECT COALESCE(SUM(u.totalTokens), 0)
        FROM AiUsageLog u
        WHERE u.organizationId = :orgId AND u.totalTokens IS NOT NULL
        """)
    long sumTotalTokensByOrganizationId(@Param("orgId") UUID organizationId);

    @Query("""
        SELECT u.featureType, COUNT(u)
        FROM AiUsageLog u
        WHERE u.organizationId = :orgId
        GROUP BY u.featureType
        ORDER BY COUNT(u) DESC
        """)
    List<Object[]> countByFeatureType(@Param("orgId") UUID organizationId);
}
