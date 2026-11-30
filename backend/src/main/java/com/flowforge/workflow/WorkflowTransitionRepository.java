package com.flowforge.workflow;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface WorkflowTransitionRepository extends JpaRepository<WorkflowTransition, UUID> {

    @Query("""
        SELECT t FROM WorkflowTransition t
        JOIN FETCH t.fromStep
        JOIN FETCH t.toStep
        WHERE t.workflowVersion.id = :versionId
        ORDER BY t.priorityOrder ASC, t.createdAt ASC
        """)
    List<WorkflowTransition> findByWorkflowVersionIdWithSteps(@Param("versionId") UUID versionId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM WorkflowTransition t WHERE t.workflowVersion.id = :versionId")
    void deleteByWorkflowVersionId(@Param("versionId") UUID versionId);
}
