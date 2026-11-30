package com.flowforge.task.service;

import com.flowforge.request.RequestStatus;
import com.flowforge.request.entity.RequestActivity;
import com.flowforge.request.entity.ServiceRequest;
import com.flowforge.request.repository.RequestActivityRepository;
import com.flowforge.request.repository.ServiceRequestRepository;
import com.flowforge.workflowengine.event.ApprovalStepReachedEvent;
import com.flowforge.workflowengine.event.WorkflowInstanceCancelledEvent;
import com.flowforge.workflowengine.event.WorkflowInstanceCompletedEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Synchronizes Phase 6 workflow execution events with Phase 7 requests and tasks
 * within the same database transaction.
 */
@Component
@RequiredArgsConstructor
public class TaskEngineListener {

    private final ServiceRequestRepository requestRepository;
    private final RequestActivityRepository requestActivityRepository;
    private final TaskService taskService;

    @EventListener
    public void onApprovalStepReached(ApprovalStepReachedEvent event) {
        ServiceRequest request = requestRepository.findByWorkflowInstanceId(event.instance().getId())
            .orElse(null);

        taskService.createTaskForApprovalStep(event.instance(), event.step(), request);

        if (request != null) {
            request.setStatus(RequestStatus.WAITING_FOR_APPROVAL);
            requestRepository.save(request);
            recordRequestActivity(request, event.instance().getInitiatedBy(),
                "WAITING_FOR_APPROVAL",
                "Reached approval step: " + event.step().getName());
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
