package com.flowforge.sla.service;

import com.flowforge.audit.AuditOutcome;
import com.flowforge.common.event.FlowForgeAuditEvent;
import com.flowforge.common.event.FlowForgeNotificationEvent;
import com.flowforge.common.exception.ResourceNotFoundException;
import com.flowforge.common.response.PageResponse;
import com.flowforge.common.util.NullSafe;
import com.flowforge.common.util.PaginationUtils;
import com.flowforge.department.Department;
import com.flowforge.notification.NotificationPriority;
import com.flowforge.notification.NotificationType;
import com.flowforge.security.CustomUserDetails;
import com.flowforge.sla.EscalationTargetType;
import com.flowforge.sla.SlaEventType;
import com.flowforge.sla.SlaStatus;
import com.flowforge.sla.dto.EscalationResponse;
import com.flowforge.sla.dto.SlaBreakdownItem;
import com.flowforge.sla.dto.SlaDashboardResponse;
import com.flowforge.sla.dto.SlaEventResponse;
import com.flowforge.sla.dto.SlaTrackingResponse;
import com.flowforge.sla.entity.EscalationRecord;
import com.flowforge.sla.entity.SlaEscalationRule;
import com.flowforge.sla.entity.SlaEvent;
import com.flowforge.sla.entity.SlaPolicy;
import com.flowforge.sla.entity.SlaTrackingRecord;
import com.flowforge.sla.repository.EscalationRecordRepository;
import com.flowforge.sla.repository.SlaEscalationRuleRepository;
import com.flowforge.sla.repository.SlaEventRepository;
import com.flowforge.sla.repository.SlaTrackingRecordRepository;
import com.flowforge.task.TaskPriority;
import com.flowforge.task.entity.TaskActivity;
import com.flowforge.task.entity.TaskAssignment;
import com.flowforge.task.entity.WorkflowTask;
import com.flowforge.task.repository.TaskActivityRepository;
import com.flowforge.task.repository.TaskAssignmentRepository;
import com.flowforge.task.repository.WorkflowTaskRepository;
import com.flowforge.user.RoleName;
import com.flowforge.user.User;
import com.flowforge.user.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class SlaMonitoringService {

    private static final List<SlaStatus> MONITORABLE_STATUSES = List.of(
        SlaStatus.ACTIVE, SlaStatus.WARNING, SlaStatus.OVERDUE
    );

    private static final Map<String, String> ALLOWED_SLA_SORT = Map.of(
        "dueAt", "dueAt",
        "startedAt", "startedAt",
        "status", "status",
        "currentEscalationLevel", "currentEscalationLevel"
    );

    private static final Map<String, String> ALLOWED_ESC_SORT = Map.of(
        "escalatedAt", "escalatedAt",
        "escalationLevel", "escalationLevel"
    );

    private final SlaTrackingRecordRepository recordRepository;
    private final SlaEscalationRuleRepository ruleRepository;
    private final SlaEventRepository eventRepository;
    private final EscalationRecordRepository escalationRepository;
    private final WorkflowTaskRepository taskRepository;
    private final TaskAssignmentRepository taskAssignmentRepository;
    private final TaskActivityRepository taskActivityRepository;
    private final UserRepository userRepository;
    private final PlatformTransactionManager transactionManager;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * Evaluates all monitorable SLA records in isolated per-record transactions.
     * Safe under concurrent scheduler runs via @Version optimistic locking and DB unique constraints.
     *
     * @return number of records processed
     */
    public int runMonitoringCycle() {
        Instant now = Instant.now();
        List<UUID> candidateIds = recordRepository.findCandidateIdsForMonitoring(MONITORABLE_STATUSES, now);
        TransactionTemplate txTemplate = new TransactionTemplate(Objects.requireNonNull(transactionManager));
        int processed = 0;

        for (UUID recordId : candidateIds) {
            try {
                Boolean updated = txTemplate.execute(status -> processSingleRecord(recordId, now));
                if (Boolean.TRUE.equals(updated)) {
                    processed++;
                }
            } catch (ObjectOptimisticLockingFailureException | DataIntegrityViolationException ex) {
                log.debug("Concurrent SLA monitoring skip for recordId={}: {}", recordId, ex.getMessage());
            }
        }
        return processed;
    }

    protected boolean processSingleRecord(UUID recordId, Instant now) {
        SlaTrackingRecord record = recordRepository.findById(NullSafe.uuid(recordId)).orElse(null);
        if (record == null || !MONITORABLE_STATUSES.contains(record.getStatus())) {
            return false;
        }

        boolean changed = false;

        // 1. Overdue detection
        if (!now.isBefore(record.getDueAt()) && record.getStatus() != SlaStatus.OVERDUE) {
            record.setStatus(SlaStatus.OVERDUE);
            record.setOverdue(true);
            record.setUpdatedAt(now);
            recordRepository.save(record);
            saveEvent(record, SlaEventType.BREACHED, "SLA deadline breached (due " + record.getDueAt() + ")", now);
            publishSlaNotification(record, NotificationType.SLA_BREACH, NotificationPriority.CRITICAL,
                "SLA breached: " + record.getTask().getTaskNumber(),
                "SLA deadline breached for task \"" + record.getTask().getTitle() + "\".",
                "SLA_BREACH", "sla-breach:" + record.getId(), record.getAssignedUser());
            publishSlaAudit(record, "SLA_BREACHED", "SLA deadline breached");
            changed = true;
        } else if (record.getStatus() == SlaStatus.ACTIVE
            && !now.isBefore(record.getWarningAt())
            && now.isBefore(record.getDueAt())) {
            // 2. Warning detection
            record.setStatus(SlaStatus.WARNING);
            record.setUpdatedAt(now);
            recordRepository.save(record);
            saveEvent(record, SlaEventType.WARNING, "SLA warning threshold reached", now);
            publishSlaNotification(record, NotificationType.SLA_WARNING, NotificationPriority.HIGH,
                "SLA warning: " + record.getTask().getTaskNumber(),
                "Task \"" + record.getTask().getTitle() + "\" is approaching its SLA deadline.",
                "SLA_WARNING", "sla-warning:" + record.getId(), record.getAssignedUser());
            publishSlaAudit(record, "SLA_WARNING", "SLA warning threshold reached");
            changed = true;
        }

        // 3. Escalation evaluation (never auto-approves or auto-rejects)
        SlaPolicy policy = record.getSlaPolicy();
        if (record.getStatus() == SlaStatus.OVERDUE
            && policy != null
            && policy.isActive()
            && policy.isEscalationEnabled()) {
            List<SlaEscalationRule> rules = ruleRepository
                .findBySlaPolicyIdOrderByEscalationLevelAsc(policy.getId());

            for (SlaEscalationRule rule : rules) {
                if (rule.getEscalationLevel() > policy.getMaxEscalationLevel()) {
                    continue;
                }
                if (rule.getEscalationLevel() <= record.getCurrentEscalationLevel()) {
                    continue;
                }
                Instant triggerAt = record.getDueAt().plus(rule.getDelayAfterDeadlineMinutes(), ChronoUnit.MINUTES);
                if (now.isBefore(triggerAt)) {
                    continue;
                }
                if (escalationRepository.existsBySlaRecordIdAndEscalationLevel(
                    record.getId(), rule.getEscalationLevel())) {
                    continue;
                }

                User targetUser = resolveEscalationTarget(record, rule);
                EscalationRecord esc = new EscalationRecord();
                esc.setOrganizationId(record.getOrganizationId());
                esc.setSlaRecord(record);
                esc.setTask(record.getTask());
                esc.setRequest(record.getRequest());
                esc.setEscalationLevel(rule.getEscalationLevel());
                esc.setTargetType(rule.getTargetType());
                esc.setTargetUser(targetUser);
                esc.setNotes("Escalated at level " + rule.getEscalationLevel()
                    + " (" + rule.getTargetType() + ")"
                    + (targetUser != null ? " to " + targetUser.getFullName() : " (no active target available)"));
                esc.setEscalatedAt(now);
                escalationRepository.save(esc);

                record.setCurrentEscalationLevel(rule.getEscalationLevel());
                record.setLastEscalatedAt(now);
                record.setUpdatedAt(now);
                recordRepository.save(record);

                saveEvent(record, SlaEventType.ESCALATED, esc.getNotes(), now);
                if (targetUser != null) {
                    publishSlaNotification(record, NotificationType.ESCALATION, NotificationPriority.CRITICAL,
                        "Task escalated (L" + rule.getEscalationLevel() + "): " + record.getTask().getTaskNumber(),
                        esc.getNotes(),
                        "ESCALATION", "sla-esc:" + record.getId() + ":L" + rule.getEscalationLevel(), targetUser);
                }
                publishSlaAudit(record, "ESCALATION_TRIGGERED", esc.getNotes());

                if (rule.isReassignTask() && targetUser != null) {
                    WorkflowTask task = record.getTask();
                    task.setAssignedUser(targetUser);
                    task.setAssignedAt(now);
                    taskRepository.save(task);
                    record.setAssignedUser(targetUser);
                    recordRepository.save(record);

                    TaskAssignment ta = new TaskAssignment();
                    ta.setTask(task);
                    ta.setOrganizationId(task.getOrganizationId());
                    ta.setAssigneeUser(targetUser);
                    ta.setAssigneeRole(task.getAssignedRole());
                    ta.setAction("ESCALATED_REASSIGN_L" + rule.getEscalationLevel());
                    ta.setNotes(esc.getNotes());
                    ta.setAssignedAt(now);
                    taskAssignmentRepository.save(ta);

                    TaskActivity act = new TaskActivity();
                    act.setTask(task);
                    act.setOrganizationId(task.getOrganizationId());
                    act.setAction("TASK_ESCALATED");
                    act.setDetails(esc.getNotes());
                    act.setOccurredAt(now);
                    taskActivityRepository.save(act);
                }
                changed = true;
            }
        }

        return changed;
    }

    // -------------------------------------------------------------------------
    // Query & Dashboard APIs
    // -------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public SlaDashboardResponse getDashboard(CustomUserDetails principal) {
        UUID orgId = NullSafe.uuid(principal.getOrganizationId());
        long active = recordRepository.countByOrganizationIdAndStatus(orgId, SlaStatus.ACTIVE);
        long warning = recordRepository.countByOrganizationIdAndStatus(orgId, SlaStatus.WARNING);
        long overdue = recordRepository.countByOrganizationIdAndStatus(orgId, SlaStatus.OVERDUE);
        long paused = recordRepository.countByOrganizationIdAndStatus(orgId, SlaStatus.PAUSED);

        long withinSla = recordRepository.countByOrganizationIdAndStatusAndWithinSla(
            orgId, SlaStatus.COMPLETED, true);
        long breachedCompleted = recordRepository.countByOrganizationIdAndStatusAndWithinSla(
            orgId, SlaStatus.COMPLETED, false);
        long totalBreached = breachedCompleted + overdue;

        long evaluated = withinSla + breachedCompleted;
        double compliancePct = evaluated == 0 ? 100.0 : Math.round((withinSla * 1000.0) / evaluated) / 10.0;

        Double avgSec = recordRepository.averageCompletionSecondsByOrganizationId(orgId);
        double avgMinutes = avgSec == null ? 0.0 : Math.round((avgSec / 60.0) * 10.0) / 10.0;

        long totalEscalations = escalationRepository.countByOrganizationId(orgId);
        Instant startOfDay = Instant.now().truncatedTo(ChronoUnit.DAYS);
        long escalationsToday = escalationRepository.countByOrganizationIdAndEscalatedAtAfter(orgId, startOfDay);

        List<SlaBreakdownItem> byDept = recordRepository.aggregateByDepartment(orgId).stream()
            .map(row -> new SlaBreakdownItem(
                row[0].toString(),
                ((Number) row[1]).longValue(),
                row[2] != null ? ((Number) row[2]).longValue() : 0L,
                row[3] != null ? ((Number) row[3]).longValue() : 0L
            ))
            .toList();

        List<SlaBreakdownItem> byWf = recordRepository.aggregateByWorkflow(orgId).stream()
            .map(row -> new SlaBreakdownItem(
                row[0].toString(),
                ((Number) row[1]).longValue(),
                row[2] != null ? ((Number) row[2]).longValue() : 0L,
                row[3] != null ? ((Number) row[3]).longValue() : 0L
            ))
            .toList();

        return new SlaDashboardResponse(
            active + warning + overdue,
            warning,
            overdue,
            paused,
            withinSla,
            totalBreached,
            compliancePct,
            avgMinutes,
            totalEscalations,
            escalationsToday,
            byDept,
            byWf
        );
    }

    @Transactional(readOnly = true)
    public PageResponse<SlaTrackingResponse> listByStatuses(
        CustomUserDetails principal,
        List<SlaStatus> statuses,
        UUID workflowId,
        UUID departmentId,
        TaskPriority priority,
        Integer minEscalationLevel,
        int page,
        int size,
        String sortBy,
        String sortDir
    ) {
        UUID orgId = NullSafe.uuid(principal.getOrganizationId());
        Pageable pageable = PaginationUtils.buildPageable(
            page, size, sortBy, sortDir, ALLOWED_SLA_SORT, "dueAt", Sort.Direction.ASC
        );
        Page<SlaTrackingRecord> result = recordRepository.searchRecords(
            orgId, statuses, workflowId, departmentId, priority, minEscalationLevel, pageable
        );
        return PageResponse.from(result.map(this::toTrackingResponse));
    }

    @Transactional(readOnly = true)
    public SlaTrackingResponse getTaskSla(CustomUserDetails principal, UUID taskId) {
        UUID orgId = NullSafe.uuid(principal.getOrganizationId());
        SlaTrackingRecord record = recordRepository.findByTaskIdAndOrganizationIdWithDetails(taskId, orgId)
            .orElseThrow(() -> new ResourceNotFoundException("SLA tracking record not found for this task"));
        enforceTaskSlaVisibility(principal, record);
        return toTrackingResponse(record);
    }

    @Transactional(readOnly = true)
    public List<SlaEventResponse> getTaskSlaHistory(CustomUserDetails principal, UUID taskId) {
        UUID orgId = NullSafe.uuid(principal.getOrganizationId());
        SlaTrackingRecord record = recordRepository.findByTaskIdAndOrganizationIdWithDetails(taskId, orgId)
            .orElseThrow(() -> new ResourceNotFoundException("SLA tracking record not found for this task"));
        enforceTaskSlaVisibility(principal, record);
        return eventRepository.findByTaskIdAndOrganizationIdOrderByOccurredAtAsc(taskId, orgId).stream()
            .map(e -> new SlaEventResponse(e.getId(), e.getTask().getId(), e.getEventType(), e.getDetails(), e.getOccurredAt()))
            .toList();
    }

    @Transactional(readOnly = true)
    public PageResponse<EscalationResponse> listEscalations(
        CustomUserDetails principal,
        Integer level,
        UUID workflowId,
        int page,
        int size,
        String sortBy,
        String sortDir
    ) {
        UUID orgId = NullSafe.uuid(principal.getOrganizationId());
        Pageable pageable = PaginationUtils.buildPageable(
            page, size, sortBy, sortDir, ALLOWED_ESC_SORT, "escalatedAt", Sort.Direction.DESC
        );
        return PageResponse.from(
            escalationRepository.searchEscalations(orgId, level, workflowId, pageable).map(this::toEscalationResponse)
        );
    }

    @Transactional(readOnly = true)
    public EscalationResponse getEscalation(CustomUserDetails principal, UUID escalationId) {
        UUID orgId = NullSafe.uuid(principal.getOrganizationId());
        EscalationRecord esc = escalationRepository.findByIdAndOrganizationIdWithDetails(escalationId, orgId)
            .orElseThrow(() -> new ResourceNotFoundException("Escalation record not found"));
        return toEscalationResponse(esc);
    }

    @Transactional(readOnly = true)
    public List<EscalationResponse> getTaskEscalations(CustomUserDetails principal, UUID taskId) {
        UUID orgId = NullSafe.uuid(principal.getOrganizationId());
        SlaTrackingRecord record = recordRepository.findByTaskIdAndOrganizationIdWithDetails(taskId, orgId)
            .orElseThrow(() -> new ResourceNotFoundException("SLA tracking record not found for this task"));
        enforceTaskSlaVisibility(principal, record);
        return escalationRepository.findByTaskIdAndOrgOrderByEscalatedAtAsc(taskId, orgId).stream()
            .map(this::toEscalationResponse)
            .toList();
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private User resolveEscalationTarget(SlaTrackingRecord record, SlaEscalationRule rule) {
        UUID orgId = record.getOrganizationId();
        EscalationTargetType targetType = rule.getTargetType();

        return switch (targetType) {
            case SPECIFIC_USER -> {
                if (rule.getTargetUser() == null) yield null;
                yield userRepository.findByIdAndOrganizationId(rule.getTargetUser().getId(), orgId)
                    .filter(u -> u != null && u.isActive())
                    .orElse(null);
            }
            case DEPARTMENT_HEAD, ASSIGNED_MANAGER -> {
                Department dept = record.getTask().getAssignedDepartment();
                if (dept == null && record.getRequest() != null) {
                    dept = record.getRequest().getDepartment();
                }
                if (dept != null && dept.getManager() != null) {
                    User mgr = userRepository.findByIdAndOrganizationId(dept.getManager().getId(), orgId).orElse(null);
                    if (mgr != null && mgr.isActive()) {
                        yield mgr;
                    }
                }
                yield userRepository.findActiveUsersByOrganizationIdAndRoleName(orgId, RoleName.MANAGER)
                    .stream().findFirst().orElse(null);
            }
            case WORKFLOW_ADMIN -> {
                User creator = record.getWorkflowInstance().getWorkflow().getCreatedBy();
                if (creator != null && creator.isActive()) {
                    yield creator;
                }
                yield userRepository.findActiveUsersByOrganizationIdAndRoleName(orgId, RoleName.ADMIN)
                    .stream().findFirst().orElse(null);
            }
        };
    }

    private void enforceTaskSlaVisibility(CustomUserDetails principal, SlaTrackingRecord record) {
        if (principal.getRoleNames().contains("ADMIN") || principal.getRoleNames().contains("MANAGER")) {
            return;
        }
        boolean isTaskAssignee = record.getAssignedUser() != null
            && record.getAssignedUser().getId().equals(principal.getId());
        boolean isRequester = record.getRequest() != null
            && record.getRequest().getRequester().getId().equals(principal.getId());
        boolean isEligibleRole = record.getTask().getAssignedUser() == null
            && record.getTask().getAssignedRole() != null
            && principal.getRoleNames().contains(record.getTask().getAssignedRole().getName().name());

        if (!isTaskAssignee && !isRequester && !isEligibleRole) {
            throw new AccessDeniedException("You do not have permission to view SLA details for this task");
        }
    }

    private void saveEvent(SlaTrackingRecord record, SlaEventType type, String details, Instant at) {
        SlaEvent ev = new SlaEvent();
        ev.setOrganizationId(record.getOrganizationId());
        ev.setSlaRecord(record);
        ev.setTask(record.getTask());
        ev.setEventType(type);
        ev.setDetails(details);
        ev.setOccurredAt(at);
        eventRepository.save(ev);
    }

    private SlaTrackingResponse toTrackingResponse(SlaTrackingRecord r) {
        Instant now = Instant.now();
        Instant effectiveEnd = r.getCompletedAt() != null
            ? r.getCompletedAt()
            : (r.getPausedAt() != null ? r.getPausedAt() : now);

        long elapsedSec = Math.max(0L, Duration.between(r.getStartedAt(), effectiveEnd).getSeconds()
            - r.getTotalPausedSeconds());
        long remainingSec = r.getCompletedAt() != null
            ? 0L
            : Duration.between(effectiveEnd, r.getDueAt()).getSeconds();

        WorkflowTask t = r.getTask();
        return new SlaTrackingResponse(
            r.getId(),
            t.getId(),
            t.getTaskNumber(),
            t.getTitle(),
            t.getPriority(),
            r.getRequest() != null ? r.getRequest().getId() : null,
            r.getRequest() != null ? r.getRequest().getRequestNumber() : null,
            r.getWorkflowInstance().getWorkflow().getId(),
            r.getWorkflowInstance().getWorkflow().getName(),
            r.getWorkflowStep().getId(),
            r.getWorkflowStep().getName(),
            r.getAssignedUser() != null ? r.getAssignedUser().getId() : null,
            r.getAssignedUser() != null ? r.getAssignedUser().getFullName() : null,
            t.getAssignedDepartment() != null ? t.getAssignedDepartment().getName() : null,
            r.getSlaPolicy() != null ? r.getSlaPolicy().getId() : null,
            r.getSlaPolicy() != null ? r.getSlaPolicy().getName() : null,
            r.getStartedAt(),
            r.getDueAt(),
            r.getWarningAt(),
            r.getPausedAt(),
            r.getTotalPausedSeconds(),
            r.getCompletedAt(),
            r.getActualDurationSeconds(),
            r.getWithinSla(),
            r.getStatus(),
            r.isOverdue(),
            elapsedSec,
            remainingSec,
            r.getCurrentEscalationLevel(),
            r.getLastEscalatedAt()
        );
    }

    private EscalationResponse toEscalationResponse(EscalationRecord e) {
        return new EscalationResponse(
            e.getId(),
            e.getSlaRecord().getId(),
            e.getTask().getId(),
            e.getTask().getTaskNumber(),
            e.getTask().getTitle(),
            e.getRequest() != null ? e.getRequest().getId() : null,
            e.getRequest() != null ? e.getRequest().getRequestNumber() : null,
            e.getTask().getWorkflowInstance().getWorkflow().getName(),
            e.getEscalationLevel(),
            e.getTargetType(),
            e.getTargetUser() != null ? e.getTargetUser().getId() : null,
            e.getTargetUser() != null ? e.getTargetUser().getFullName() : null,
            e.getNotes(),
            e.getEscalatedAt()
        );
    }

    private void publishSlaNotification(
        SlaTrackingRecord record,
        NotificationType type,
        NotificationPriority priority,
        String title,
        String message,
        String emailTemplate,
        String dedupKey,
        User recipient
    ) {
        if (recipient == null) {
            return;
        }
        NullSafe.publish(eventPublisher, FlowForgeNotificationEvent.builder()
            .organizationId(record.getOrganizationId())
            .recipientUserId(recipient.getId())
            .recipientEmail(recipient.getEmail())
            .recipientName(recipient.getFullName())
            .type(type)
            .priority(priority)
            .title(title)
            .message(message)
            .relatedRequestId(record.getRequest() != null ? record.getRequest().getId() : null)
            .relatedTaskId(record.getTask() != null ? record.getTask().getId() : null)
            .actionUrl("/pages/task-detail.html?id=" + record.getTask().getId())
            .emailTemplate(emailTemplate)
            .emailSubject("[FlowForge] " + title)
            .dedupKey(dedupKey)
            .sendEmail(true)
            .build());
    }

    private void publishSlaAudit(SlaTrackingRecord record, String action, String reason) {
        NullSafe.publish(eventPublisher, FlowForgeAuditEvent.builder()
            .organizationId(record.getOrganizationId())
            .actorName("SYSTEM")
            .actorRole("SYSTEM")
            .action(action)
            .entityType("SLA")
            .entityId(record.getId().toString())
            .entityDisplay(record.getTask() != null ? record.getTask().getTaskNumber() : record.getId().toString())
            .outcome(AuditOutcome.SUCCESS)
            .reason(reason)
            .newState(record.getStatus() != null ? record.getStatus().name() : null)
            .build());
    }
}
