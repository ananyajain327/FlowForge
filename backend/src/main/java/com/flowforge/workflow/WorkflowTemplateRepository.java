package com.flowforge.workflow;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WorkflowTemplateRepository extends JpaRepository<WorkflowTemplate, UUID> {

    List<WorkflowTemplate> findByActiveTrueOrderByCategoryAscNameAsc();

    Optional<WorkflowTemplate> findByIdAndActiveTrue(UUID id);

    Optional<WorkflowTemplate> findByCodeIgnoreCase(String code);

    @Query("""
        SELECT t FROM WorkflowTemplate t
        WHERE t.active = true
          AND (t.publicTemplate = true OR t.organizationId = :orgId)
        ORDER BY t.publicTemplate ASC, t.category ASC, t.name ASC
        """)
    List<WorkflowTemplate> findVisibleToOrganization(@Param("orgId") UUID orgId);
}
