package com.flowforge.sla.repository;

import com.flowforge.sla.SlaStatus;
import com.flowforge.sla.entity.SlaTrackingRecord;
import com.flowforge.task.TaskPriority;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SlaTrackingRecordRepository extends JpaRepository<SlaTrackingRecord, UUID> {

    @Query("""
        SELECT r FROM SlaTrackingRecord r
        JOIN FETCH r.task t
        LEFT JOIN FETCH r.request req
        JOIN FETCH r.workflowInstance wi
        JOIN FETCH wi.workflow wf
        JOIN FETCH r.workflowStep ws
        LEFT JOIN FETCH r.slaPolicy sp
        LEFT JOIN FETCH r.assignedUser au
        LEFT JOIN FETCH t.assignedDepartment ad
        WHERE t.id = :taskId AND r.organizationId = :orgId
        """)
    Optional<SlaTrackingRecord> findByTaskIdAndOrganizationIdWithDetails(
        @Param("taskId") UUID taskId,
        @Param("orgId") UUID orgId
    );

    Optional<SlaTrackingRecord> findByTaskId(UUID taskId);

    List<SlaTrackingRecord> findByWorkflowInstanceIdAndStatusIn(UUID workflowInstanceId, Collection<SlaStatus> statuses);

    @Query("""
        SELECT r.id FROM SlaTrackingRecord r
        WHERE r.status IN :statuses
          AND (r.warningAt <= :now OR r.dueAt <= :now)
        ORDER BY r.dueAt ASC
        """)
    List<UUID> findCandidateIdsForMonitoring(
        @Param("statuses") Collection<SlaStatus> statuses,
        @Param("now") Instant now
    );

    @Query(
        value = """
            SELECT r FROM SlaTrackingRecord r
            JOIN FETCH r.task t
            LEFT JOIN FETCH r.request req
            JOIN FETCH r.workflowInstance wi
            JOIN FETCH wi.workflow wf
            JOIN FETCH r.workflowStep ws
            LEFT JOIN FETCH r.slaPolicy sp
            LEFT JOIN FETCH r.assignedUser au
            LEFT JOIN FETCH t.assignedDepartment ad
            WHERE r.organizationId = :orgId
              AND r.status IN :statuses
              AND (:workflowId IS NULL OR wf.id = :workflowId)
              AND (:departmentId IS NULL OR ad.id = :departmentId)
              AND (:priority IS NULL OR t.priority = :priority)
              AND (:minEscalationLevel IS NULL OR r.currentEscalationLevel >= :minEscalationLevel)
            """,
        countQuery = """
            SELECT COUNT(r) FROM SlaTrackingRecord r
            JOIN r.task t
            JOIN r.workflowInstance wi
            JOIN wi.workflow wf
            LEFT JOIN t.assignedDepartment ad
            WHERE r.organizationId = :orgId
              AND r.status IN :statuses
              AND (:workflowId IS NULL OR wf.id = :workflowId)
              AND (:departmentId IS NULL OR ad.id = :departmentId)
              AND (:priority IS NULL OR t.priority = :priority)
              AND (:minEscalationLevel IS NULL OR r.currentEscalationLevel >= :minEscalationLevel)
            """
    )
    Page<SlaTrackingRecord> searchRecords(
        @Param("orgId") UUID orgId,
        @Param("statuses") Collection<SlaStatus> statuses,
        @Param("workflowId") UUID workflowId,
        @Param("departmentId") UUID departmentId,
        @Param("priority") TaskPriority priority,
        @Param("minEscalationLevel") Integer minEscalationLevel,
        Pageable pageable
    );

    long countByOrganizationIdAndStatus(UUID organizationId, SlaStatus status);

    long countByOrganizationIdAndStatusIn(UUID organizationId, Collection<SlaStatus> statuses);

    long countByOrganizationIdAndStatusAndWithinSla(UUID organizationId, SlaStatus status, boolean withinSla);

    @Query("""
        SELECT AVG(r.actualDurationSeconds)
        FROM SlaTrackingRecord r
        WHERE r.organizationId = :orgId
          AND r.status = com.flowforge.sla.SlaStatus.COMPLETED
          AND r.actualDurationSeconds IS NOT NULL
        """)
    Double averageCompletionSecondsByOrganizationId(@Param("orgId") UUID orgId);

    @Query("""
        SELECT COALESCE(ad.name, 'Unassigned'),
               COUNT(r),
               SUM(CASE WHEN r.withinSla = true THEN 1 ELSE 0 END),
               SUM(CASE WHEN r.overdue = true OR r.withinSla = false THEN 1 ELSE 0 END)
        FROM SlaTrackingRecord r
        JOIN r.task t
        LEFT JOIN t.assignedDepartment ad
        WHERE r.organizationId = :orgId
        GROUP BY ad.id, ad.name
        ORDER BY COUNT(r) DESC
        """)
    List<Object[]> aggregateByDepartment(@Param("orgId") UUID orgId);

    @Query("""
        SELECT wf.name,
               COUNT(r),
               SUM(CASE WHEN r.withinSla = true THEN 1 ELSE 0 END),
               SUM(CASE WHEN r.overdue = true OR r.withinSla = false THEN 1 ELSE 0 END)
        FROM SlaTrackingRecord r
        JOIN r.workflowInstance wi
        JOIN wi.workflow wf
        WHERE r.organizationId = :orgId
        GROUP BY wf.id, wf.name
        ORDER BY COUNT(r) DESC
        """)
    List<Object[]> aggregateByWorkflow(@Param("orgId") UUID orgId);
}
