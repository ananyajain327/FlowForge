package com.flowforge.task.service;

import com.flowforge.approval.PolicyExecutionStatus;
import com.flowforge.approval.entity.ApprovalPolicyExecution;
import com.flowforge.approval.repository.ApprovalPolicyExecutionRepository;
import com.flowforge.common.event.FlowForgeNotificationEvent;
import com.flowforge.common.util.NullSafe;
import com.flowforge.notification.NotificationPriority;
import com.flowforge.notification.NotificationType;
import com.flowforge.request.RequestStatus;
import com.flowforge.request.entity.RequestActivity;
import com.flowforge.request.entity.ServiceRequest;
import com.flowforge.request.repository.RequestActivityRepository;
import com.flowforge.request.repository.ServiceRequestRepository;
import com.flowforge.user.User;
import com.flowforge.workflow.ApprovalPolicy;
import com.flowforge.workflow.WorkflowJsonMapper;
import com.flowforge.workflow.WorkflowStep;
import com.flowforge.workflowengine.entity.WorkflowInstance;
import com.flowforge.workflowengine.event.ApprovalStepReachedEvent;
import com.flowforge.workflowengine.event.WorkflowInstanceCancelledEvent;
import com.flowforge.workflowengine.event.WorkflowInstanceCompletedEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;

/**
 * Synchronizes Phase 6 workflow execution events with Phase 7/8 requests, tasks, and approval policies
 * within the same database transaction.
 */
@Component
@RequiredArgsConstructor
public class TaskEngineListener {

    private final ServiceRequestRepository requestRepository;
    private final RequestActivityRepository requestActivityRepository;
    private final TaskService taskService;
    private final TaskAssignmentResolver assignmentResolver;
    private final ApprovalPolicyExecutionRepository policyExecutionRepository;
    private final WorkflowJsonMapper workflowJsonMapper;
    private final ApplicationEventPublisher eventPublisher;

    @EventListener
    public void onApprovalStepReached(ApprovalStepReachedEvent event) {
        WorkflowInstance instance = event.instance();
        WorkflowStep step = event.step();

        ServiceRequest request = requestRepository.findByWorkflowInstanceId(instance.getId())
            .orElse(null);

        ApprovalPolicy policy = step.getApprovalPolicy() == null
            ? ApprovalPolicy.ANY_ONE : step.getApprovalPolicy();

        List<User> approvers = assignmentResolver.resolveApproverSequence(instance, step, request);
        int nextRound = policyExecutionRepository
            .findTopByWorkflowInstanceIdAndWorkflowStepIdOrderByRoundNumberDesc(instance.getId(), step.getId())
            .map(prev -> prev.getRoundNumber() + 1)
            .orElse(1);

        int requiredCount = (policy == ApprovalPolicy.ANY_ONE || approvers.isEmpty())
            ? 1 : approvers.size();

        ApprovalPolicyExecution exec = new ApprovalPolicyExecution();
        exec.setOrganizationId(instance.getOrganizationId());
        exec.setWorkflowInstance(instance);
        exec.setWorkflowStep(step);
        exec.setRoundNumber(nextRound);
        exec.setPolicy(policy);
        exec.setRequiredCount(requiredCount);
        exec.setApprovedCount(0);
        exec.setRejectedCount(0);
        exec.setCurrentSequenceIndex(0);
        exec.setApproverIdsJson(workflowJsonMapper.writeJson(
            approvers.stream().map(u -> u.getId().toString()).toList()
        ));
        exec.setStatus(PolicyExecutionStatus.PENDING);
        exec.setUpdatedAt(Instant.now());
        policyExecutionRepository.save(exec);

        if (policy == ApprovalPolicy.SEQUENTIAL && !approvers.isEmpty()) {
            taskService.createTaskForSpecificApprover(instance, step, request, approvers.get(0), 0);
        } else if ((policy == ApprovalPolicy.ALL_APPROVERS || policy == ApprovalPolicy.PARALLEL) && !approvers.isEmpty()) {
            for (int i = 0; i < approvers.size(); i++) {
                taskService.createTaskForSpecificApprover(instance, step, request, approvers.get(i), i);
            }
        } else {
            taskService.createTaskForApprovalStep(instance, step, request);
        }

        if (request != null) {
            request.setStatus(RequestStatus.WAITING_FOR_APPROVAL);
            requestRepository.save(request);
            recordRequestActivity(request, instance.getInitiatedBy(),
                "WAITING_FOR_APPROVAL",
                "Reached approval step: " + step.getName());
        }
    }

    @EventListener
    public void onInstanceCompleted(WorkflowInstanceCompletedEvent event) {
        requestRepository.findByWorkflowInstanceId(event.instance().getId()).ifPresent(request -> {
            request.setStatus(RequestStatus.COMPLETED);
            request.setCompletedAt(event.instance().getCompletedAt() != null
                ? event.instance().getCompletedAt()
                : Instant.now());
            requestRepository.save(request);
            recordRequestActivity(request, event.instance().getInitiatedBy(),
                "REQUEST_COMPLETED", "Workflow execution completed");
            if (request.getRequester() != null) {
                NullSafe.publish(eventPublisher, FlowForgeNotificationEvent.builder()
                    .organizationId(request.getOrganizationId())
                    .recipientUserId(request.getRequester().getId())
                    .recipientEmail(request.getRequester().getEmail())
                    .recipientName(request.getRequester().getFullName())
                    .type(NotificationType.REQUEST_COMPLETED)
                    .priority(NotificationPriority.NORMAL)
                    .title("Request completed: " + request.getRequestNumber())
                    .message("Your request \"" + request.getTitle() + "\" (" + request.getRequestNumber() + ") has completed all workflow steps.")
                    .relatedRequestId(request.getId())
                    .relatedWorkflowId(request.getWorkflow() != null ? request.getWorkflow().getId() : null)
                    .actionUrl("/pages/request-detail.html?id=" + request.getId())
                    .emailTemplate("REQUEST_STATUS_UPDATE")
                    .emailSubject("[FlowForge] Request Completed: " + request.getRequestNumber())
                    .dedupKey("req-completed:" + request.getId())
                    .sendEmail(true)
                    .build());
            }
        });
    }

    @EventListener
    public void onInstanceCancelled(WorkflowInstanceCancelledEvent event) {
        taskService.cancelOpenTasksForInstance(
            event.instance().getId(),
            event.actor(),
            event.reason()
        );

        requestRepository.findByWorkflowInstanceId(event.instance().getId()).ifPresent(request -> {
            if (request.getStatus() != RequestStatus.CANCELLED) {
                request.setStatus(RequestStatus.CANCELLED);
                request.setCompletedAt(Instant.now());
                requestRepository.save(request);
                recordRequestActivity(request, event.actor(),
                    "REQUEST_CANCELLED", event.reason());
            }
        });
    }

    private void recordRequestActivity(
        ServiceRequest request,
        com.flowforge.user.User actor,
        String action,
        String details
    ) {
        RequestActivity act = new RequestActivity();
        act.setRequest(request);
        act.setOrganizationId(request.getOrganizationId());
        act.setActor(actor);
        act.setAction(action);
        act.setDetails(details);
        act.setOccurredAt(Instant.now());
        requestActivityRepository.save(act);
    }
}
