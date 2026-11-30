package com.flowforge.workflow;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface WorkflowStepRepository extends JpaRepository<WorkflowStep, UUID> {

    @Query("""
        SELECT s FROM WorkflowStep s
        LEFT JOIN FETCH s.assigneeRole
        LEFT JOIN FETCH s.assigneeUser
        WHERE s.workflowVersion.id = :versionId
        ORDER BY s.stepOrder ASC
        """)
    List<WorkflowStep> findByWorkflowVersionIdWithAssignees(@Param("versionId") UUID versionId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM WorkflowStep s WHERE s.workflowVersion.id = :versionId")
    void deleteByWorkflowVersionId(@Param("versionId") UUID versionId);
}
