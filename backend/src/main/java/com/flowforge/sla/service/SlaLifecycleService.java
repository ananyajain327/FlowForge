package com.flowforge.sla.service;

import com.flowforge.audit.AuditOutcome;
import com.flowforge.common.event.FlowForgeAuditEvent;
import com.flowforge.common.util.NullSafe;
import com.flowforge.sla.SlaDurationUnit;
import com.flowforge.sla.SlaEventType;
import com.flowforge.sla.SlaStatus;
import com.flowforge.sla.entity.SlaEvent;
import com.flowforge.sla.entity.SlaPolicy;
import com.flowforge.sla.entity.SlaTrackingRecord;
import com.flowforge.sla.repository.SlaEventRepository;
import com.flowforge.sla.repository.SlaPolicyRepository;
import com.flowforge.sla.repository.SlaTrackingRecordRepository;
import com.flowforge.task.entity.WorkflowTask;
import com.flowforge.task.repository.WorkflowTaskRepository;
import com.flowforge.workflow.WorkflowJsonMapper;
import com.flowforge.workflow.WorkflowStep;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Manages the full SLA tracking lifecycle for workflow tasks:
 * start, complete, cancel, reassign (preserving original deadline), pause, and resume.
 */
@Service
@RequiredArgsConstructor
public class SlaLifecycleService {

    private static final List<SlaStatus> ACTIVE_STATES = List.of(
        SlaStatus.ACTIVE, SlaStatus.WARNING, SlaStatus.OVERDUE
    );

    private final SlaPolicyRepository policyRepository;
    private final SlaTrackingRecordRepository recordRepository;
    private final SlaEventRepository eventRepository;
    private final WorkflowTaskRepository taskRepository;
    private final WorkflowJsonMapper workflowJsonMapper;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional
    public void startSlaForTask(WorkflowTask task) {
        if (recordRepository.findByTaskId(task.getId()).isPresent()) {
            return;
        }

        UUID orgId = task.getOrganizationId();
        WorkflowStep step = task.getWorkflowStep();
        UUID workflowId = task.getWorkflowInstance().getWorkflow().getId();

        Optional<SlaPolicy> policyOpt = policyRepository
            .findFirstByOrganizationIdAndWorkflowStepIdAndActiveTrueOrderByUpdatedAtDesc(orgId, step.getId());
        if (policyOpt.isEmpty()) {
            policyOpt = policyRepository
                .findFirstByOrganizationIdAndWorkflowIdAndWorkflowStepIsNullAndActiveTrueOrderByUpdatedAtDesc(
                    orgId, workflowId);
        }

        SlaPolicy policy = policyOpt.orElse(null);
        long durationSeconds = resolveDurationSeconds(policy, task, step);
        if (durationSeconds <= 0) {
            return; // Neither SLA policy nor step deadline configured
        }

        int warningPct = policy != null ? policy.getWarningThresholdPercent() : 75;
        Instant startedAt = Instant.now();
        Instant dueAt = startedAt.plusSeconds(durationSeconds);
        long warningOffset = Math.max(1L, (durationSeconds * warningPct) / 100L);
        Instant warningAt = startedAt.plusSeconds(warningOffset);

        SlaTrackingRecord record = new SlaTrackingRecord();
        record.setOrganizationId(orgId);
        record.setTask(task);
        record.setRequest(task.getRequest());
        record.setWorkflowInstance(task.getWorkflowInstance());
        record.setWorkflowStep(step);
        record.setSlaPolicy(policy);
        record.setAssignedUser(task.getAssignedUser());
        record.setStartedAt(startedAt);
        record.setDueAt(dueAt);
        record.setWarningAt(warningAt);
        record.setStatus(SlaStatus.ACTIVE);
        record.setUpdatedAt(startedAt);
        record = recordRepository.save(record);

        task.setDueAt(dueAt);
        taskRepository.save(task);

        recordEvent(record, SlaEventType.STARTED,
            "SLA started" + (policy != null ? " under policy '" + policy.getName() + "'" : "")
            + " (due " + dueAt + ")");
    }

    @Transactional
    public void completeSlaForTask(WorkflowTask task) {
        recordRepository.findByTaskId(task.getId()).ifPresent(record -> {
            if (record.getStatus() == SlaStatus.COMPLETED || record.getStatus() == SlaStatus.CANCELLED) {
                return;
            }
            Instant now = Instant.now();
            long rawSeconds = Math.max(0L, Duration.between(record.getStartedAt(), now).getSeconds());
            long effectiveSeconds = Math.max(0L, rawSeconds - record.getTotalPausedSeconds());
            boolean withinSla = !now.isAfter(record.getDueAt());

            record.setCompletedAt(now);
            record.setActualDurationSeconds(effectiveSeconds);
            record.setWithinSla(withinSla);
            record.setOverdue(!withinSla);
            record.setStatus(SlaStatus.COMPLETED);
            record.setUpdatedAt(now);
            recordRepository.save(record);

            recordEvent(record, SlaEventType.COMPLETED,
                withinSla ? "Completed within SLA" : "Completed after SLA deadline");
            publishLifecycleAudit(record, "SLA_RESOLVED",
                withinSla ? "Completed within SLA" : "Completed after SLA deadline");
        });
    }

    @Transactional
    public void cancelSlaForTask(WorkflowTask task, String reason) {
        recordRepository.findByTaskId(task.getId()).ifPresent(record -> {
            if (record.getStatus() == SlaStatus.COMPLETED || record.getStatus() == SlaStatus.CANCELLED) {
                return;
            }
            Instant now = Instant.now();
            record.setStatus(SlaStatus.CANCELLED);
            record.setCompletedAt(now);
            record.setUpdatedAt(now);
            recordRepository.save(record);
            recordEvent(record, SlaEventType.CANCELLED, reason != null ? reason : "Task cancelled");
        });
    }

    /**
     * Updates the assignee reference on an existing SLA record without resetting timers.
     */
    @Transactional
    public void updateAssignedUser(WorkflowTask task) {
        recordRepository.findByTaskId(task.getId()).ifPresent(record -> {
            record.setAssignedUser(task.getAssignedUser());
            record.setUpdatedAt(Instant.now());
            recordRepository.save(record);
        });
    }

    @Transactional
    public void pauseSlaForInstance(UUID instanceId, String reason) {
        Instant now = Instant.now();
        for (SlaTrackingRecord record : recordRepository.findByWorkflowInstanceIdAndStatusIn(instanceId, ACTIVE_STATES)) {
            record.setPausedAt(now);
            record.setStatus(SlaStatus.PAUSED);
            record.setUpdatedAt(now);
            recordRepository.save(record);
            recordEvent(record, SlaEventType.PAUSED, reason != null ? reason : "SLA paused awaiting information");
            publishLifecycleAudit(record, "SLA_PAUSED", reason);
        }
    }

    @Transactional
    public void resumeSlaForInstance(UUID instanceId) {
        Instant now = Instant.now();
        List<SlaTrackingRecord> paused = recordRepository.findByWorkflowInstanceIdAndStatusIn(
            instanceId, List.of(SlaStatus.PAUSED));

        for (SlaTrackingRecord record : paused) {
            long pausedSec = record.getPausedAt() != null
                ? Math.max(0L, Duration.between(record.getPausedAt(), now).getSeconds())
                : 0L;

            record.setTotalPausedSeconds(record.getTotalPausedSeconds() + pausedSec);
            record.setDueAt(record.getDueAt().plusSeconds(pausedSec));
            record.setWarningAt(record.getWarningAt().plusSeconds(pausedSec));
            record.setPausedAt(null);

            if (!now.isBefore(record.getDueAt())) {
                record.setStatus(SlaStatus.OVERDUE);
                record.setOverdue(true);
            } else if (!now.isBefore(record.getWarningAt())) {
                record.setStatus(SlaStatus.WARNING);
            } else {
                record.setStatus(SlaStatus.ACTIVE);
            }
            record.setUpdatedAt(now);
            recordRepository.save(record);

            WorkflowTask task = record.getTask();
            task.setDueAt(record.getDueAt());
            taskRepository.save(task);

            recordEvent(record, SlaEventType.RESUMED,
                "SLA resumed (+ " + pausedSec + "s paused offset; new due " + record.getDueAt() + ")");
            publishLifecycleAudit(record, "SLA_RESUMED", "Resumed after " + pausedSec + "s pause");
        }
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private long resolveDurationSeconds(SlaPolicy policy, WorkflowTask task, WorkflowStep step) {
        if (policy != null) {
            int value = policy.getDurationValue();
            Map<String, Object> prioMap = workflowJsonMapper.readMap(policy.getPriorityDurationsJson());
            Object override = prioMap.get(task.getPriority().name());
            if (override instanceof Number n && n.intValue() > 0) {
                value = n.intValue();
            }
            return toSeconds(value, policy.getDurationUnit());
        }
        if (step.getApprovalDeadlineHours() != null && step.getApprovalDeadlineHours() > 0) {
            return step.getApprovalDeadlineHours() * 3600L;
        }
        return 0L;
    }

    private long toSeconds(int value, SlaDurationUnit unit) {
        return switch (unit) {
            case MINUTES -> value * 60L;
            case HOURS -> value * 3600L;
            case DAYS -> value * 86400L;
        };
    }

    private void recordEvent(SlaTrackingRecord record, SlaEventType type, String details) {
        SlaEvent ev = new SlaEvent();
        ev.setOrganizationId(record.getOrganizationId());
        ev.setSlaRecord(record);
        ev.setTask(record.getTask());
        ev.setEventType(type);
        ev.setDetails(details);
        ev.setOccurredAt(Instant.now());
        eventRepository.save(ev);
    }

    private void publishLifecycleAudit(SlaTrackingRecord record, String action, String reason) {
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
