package com.flowforge.task.repository;

import com.flowforge.task.TaskPriority;
import com.flowforge.task.TaskStatus;
import com.flowforge.task.entity.WorkflowTask;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WorkflowTaskRepository extends JpaRepository<WorkflowTask, UUID> {

    @Query("""
        SELECT t FROM WorkflowTask t
        LEFT JOIN FETCH t.request r
        JOIN FETCH t.workflowInstance wi
        JOIN FETCH wi.workflow
        JOIN FETCH t.workflowStep
        LEFT JOIN FETCH t.assignedUser
        LEFT JOIN FETCH t.assignedRole
        LEFT JOIN FETCH t.assignedDepartment
        WHERE t.id = :id AND t.organizationId = :orgId
        """)
    Optional<WorkflowTask> findByIdAndOrganizationIdWithDetails(
        @Param("id") UUID id,
        @Param("orgId") UUID orgId
    );

    @Query("""
        SELECT t.workflowInstance.id FROM WorkflowTask t
        WHERE t.id = :id AND t.organizationId = :orgId
        """)
    Optional<UUID> findWorkflowInstanceIdByIdAndOrganizationId(
        @Param("id") UUID id,
        @Param("orgId") UUID orgId
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM WorkflowTask t WHERE t.id = :id AND t.organizationId = :orgId")
    Optional<WorkflowTask> findByIdAndOrganizationIdForUpdate(
        @Param("id") UUID id,
        @Param("orgId") UUID orgId
    );

    boolean existsByWorkflowInstanceIdAndWorkflowStepIdAndStatusIn(
        UUID workflowInstanceId,
        UUID workflowStepId,
        Collection<TaskStatus> statuses
    );

    List<WorkflowTask> findByWorkflowInstanceIdAndStatusIn(
        UUID workflowInstanceId,
        Collection<TaskStatus> statuses
    );

    @Query("""
        SELECT t FROM WorkflowTask t
        LEFT JOIN FETCH t.assignedUser
        LEFT JOIN FETCH t.assignedRole
        LEFT JOIN FETCH t.assignedDepartment
        JOIN FETCH t.workflowStep
        WHERE t.request.id = :requestId AND t.organizationId = :orgId
        ORDER BY t.createdAt ASC
        """)
    List<WorkflowTask> findByRequestIdAndOrganizationIdOrderByCreatedAtAsc(
        @Param("requestId") UUID requestId,
        @Param("orgId") UUID orgId
    );

    @Query(
        value = """
            SELECT t FROM WorkflowTask t
            LEFT JOIN FETCH t.request r
            JOIN FETCH t.workflowInstance wi
            JOIN FETCH wi.workflow wf
            JOIN FETCH t.workflowStep
            LEFT JOIN FETCH t.assignedUser au
            LEFT JOIN FETCH t.assignedRole ar
            LEFT JOIN FETCH t.assignedDepartment ad
            WHERE t.organizationId = :orgId
              AND (:restrictToUser = false OR au.id = :userId
                   OR (au IS NULL AND ar IS NOT NULL AND ar.name IN :userRoles
                       AND (ad IS NULL OR ad.id = :userDeptId)))
              AND (:inboxMode IS NULL
                   OR (:inboxMode = 'ASSIGNED' AND au.id = :userId)
                   OR (:inboxMode = 'UNASSIGNED' AND au IS NULL AND ar IS NOT NULL AND ar.name IN :userRoles
                       AND (ad IS NULL OR ad.id = :userDeptId))
                   OR (:inboxMode = 'COMPLETED' AND au.id = :userId AND t.status = com.flowforge.task.TaskStatus.COMPLETED)
                   OR (:inboxMode = 'OVERDUE' AND t.dueAt IS NOT NULL AND t.dueAt < :now
                       AND t.status IN (com.flowforge.task.TaskStatus.PENDING, com.flowforge.task.TaskStatus.IN_PROGRESS)))
              AND (:status IS NULL OR t.status = :status)
              AND (:priority IS NULL OR t.priority = :priority)
              AND (:workflowId IS NULL OR wf.id = :workflowId)
              AND (:departmentId IS NULL OR ad.id = :departmentId)
              AND (:overdueOnly = false OR (t.dueAt IS NOT NULL AND t.dueAt < :now
                   AND t.status IN (com.flowforge.task.TaskStatus.PENDING, com.flowforge.task.TaskStatus.IN_PROGRESS)))
              AND (:fromDate IS NULL OR t.createdAt >= :fromDate)
              AND (:toDate IS NULL OR t.createdAt <= :toDate)
              AND (:search IS NULL
                   OR LOWER(t.taskNumber) LIKE LOWER(CONCAT('%', :search, '%'))
                   OR LOWER(t.title) LIKE LOWER(CONCAT('%', :search, '%'))
                   OR LOWER(COALESCE(r.requestNumber, '')) LIKE LOWER(CONCAT('%', :search, '%')))
            """,
        countQuery = """
            SELECT COUNT(t) FROM WorkflowTask t
            LEFT JOIN t.request r
            JOIN t.workflowInstance wi
            JOIN wi.workflow wf
            LEFT JOIN t.assignedUser au
            LEFT JOIN t.assignedRole ar
            LEFT JOIN t.assignedDepartment ad
            WHERE t.organizationId = :orgId
              AND (:restrictToUser = false OR au.id = :userId
                   OR (au IS NULL AND ar IS NOT NULL AND ar.name IN :userRoles
                       AND (ad IS NULL OR ad.id = :userDeptId)))
              AND (:inboxMode IS NULL
                   OR (:inboxMode = 'ASSIGNED' AND au.id = :userId)
                   OR (:inboxMode = 'UNASSIGNED' AND au IS NULL AND ar IS NOT NULL AND ar.name IN :userRoles
                       AND (ad IS NULL OR ad.id = :userDeptId))
                   OR (:inboxMode = 'COMPLETED' AND au.id = :userId AND t.status = com.flowforge.task.TaskStatus.COMPLETED)
                   OR (:inboxMode = 'OVERDUE' AND t.dueAt IS NOT NULL AND t.dueAt < :now
                       AND t.status IN (com.flowforge.task.TaskStatus.PENDING, com.flowforge.task.TaskStatus.IN_PROGRESS)))
              AND (:status IS NULL OR t.status = :status)
              AND (:priority IS NULL OR t.priority = :priority)
              AND (:workflowId IS NULL OR wf.id = :workflowId)
              AND (:departmentId IS NULL OR ad.id = :departmentId)
              AND (:overdueOnly = false OR (t.dueAt IS NOT NULL AND t.dueAt < :now
                   AND t.status IN (com.flowforge.task.TaskStatus.PENDING, com.flowforge.task.TaskStatus.IN_PROGRESS)))
              AND (:fromDate IS NULL OR t.createdAt >= :fromDate)
              AND (:toDate IS NULL OR t.createdAt <= :toDate)
              AND (:search IS NULL
                   OR LOWER(t.taskNumber) LIKE LOWER(CONCAT('%', :search, '%'))
                   OR LOWER(t.title) LIKE LOWER(CONCAT('%', :search, '%'))
                   OR LOWER(COALESCE(r.requestNumber, '')) LIKE LOWER(CONCAT('%', :search, '%')))
            """
    )
    Page<WorkflowTask> searchTasks(
        @Param("orgId") UUID orgId,
        @Param("restrictToUser") boolean restrictToUser,
        @Param("userId") UUID userId,
        @Param("userRoles") Collection<com.flowforge.user.RoleName> userRoles,
        @Param("userDeptId") UUID userDeptId,
        @Param("inboxMode") String inboxMode,
        @Param("status") TaskStatus status,
        @Param("priority") TaskPriority priority,
        @Param("workflowId") UUID workflowId,
        @Param("departmentId") UUID departmentId,
        @Param("overdueOnly") boolean overdueOnly,
        @Param("now") Instant now,
        @Param("fromDate") Instant fromDate,
        @Param("toDate") Instant toDate,
        @Param("search") String search,
        Pageable pageable
    );

    long countByOrganizationIdAndStatusIn(UUID organizationId, Collection<TaskStatus> statuses);

    long countByOrganizationIdAndAssignedUserIdAndStatusIn(UUID organizationId, UUID userId, Collection<TaskStatus> statuses);

    long countByOrganizationIdAndAssignedUserIdAndPriorityInAndStatusIn(
        UUID organizationId, UUID userId, Collection<TaskPriority> priorities, Collection<TaskStatus> statuses
    );

    @Query("""
        SELECT COUNT(t) FROM WorkflowTask t
        WHERE t.organizationId = :orgId
          AND t.status IN :statuses
          AND t.dueAt IS NOT NULL
          AND t.dueAt < :now
        """)
    long countOverdueInOrg(
        @Param("orgId") UUID orgId,
        @Param("statuses") Collection<TaskStatus> statuses,
        @Param("now") Instant now
    );

    @Query("""
        SELECT COUNT(t) FROM WorkflowTask t
        WHERE t.organizationId = :orgId
          AND t.assignedUser.id = :userId
          AND t.status IN :statuses
          AND t.dueAt IS NOT NULL
          AND t.dueAt < :now
        """)
    long countOverdueForUser(
        @Param("orgId") UUID orgId,
        @Param("userId") UUID userId,
        @Param("statuses") Collection<TaskStatus> statuses,
        @Param("now") Instant now
    );

    @Query("""
        SELECT COUNT(t) FROM WorkflowTask t
        LEFT JOIN t.assignedRole ar
        LEFT JOIN t.assignedDepartment ad
        WHERE t.organizationId = :orgId
          AND t.assignedUser IS NULL
          AND t.status IN :statuses
          AND ar IS NOT NULL
          AND ar.name IN :userRoles
          AND (ad IS NULL OR ad.id = :userDeptId)
        """)
    long countEligibleUnassignedForUser(
        @Param("orgId") UUID orgId,
        @Param("statuses") Collection<TaskStatus> statuses,
        @Param("userRoles") Collection<com.flowforge.user.RoleName> userRoles,
        @Param("userDeptId") UUID userDeptId
    );
}
