package com.flowforge.ai.controller;

import com.flowforge.ai.dto.AiAnalyticsInsightResponse;
import com.flowforge.ai.dto.AiAnalyticsQuestionRequest;
import com.flowforge.ai.dto.AiChatRequest;
import com.flowforge.ai.dto.AiChatResponse;
import com.flowforge.ai.dto.AiConversationDto;
import com.flowforge.ai.dto.AiMessageDto;
import com.flowforge.ai.dto.AiRequestSummaryResponse;
import com.flowforge.ai.dto.AiStatusResponse;
import com.flowforge.ai.dto.AiUsageLogDto;
import com.flowforge.ai.dto.AiUsageSummaryResponse;
import com.flowforge.ai.dto.AiWorkflowDraftResponse;
import com.flowforge.ai.dto.AiWorkflowExplanationResponse;
import com.flowforge.ai.dto.AiWorkflowModifyResponse;
import com.flowforge.ai.dto.ExplainWorkflowAiRequest;
import com.flowforge.ai.dto.GenerateWorkflowAiRequest;
import com.flowforge.ai.dto.ModifyWorkflowAiRequest;
import com.flowforge.ai.service.AiAnalyticsService;
import com.flowforge.ai.service.AiChatService;
import com.flowforge.ai.service.AiRequestService;
import com.flowforge.ai.service.AiUsageService;
import com.flowforge.ai.service.AiWorkflowService;
import com.flowforge.common.constants.AppConstants;
import com.flowforge.common.response.ApiResponse;
import com.flowforge.common.util.PaginationUtils;
import com.flowforge.security.CustomUserDetails;
import com.flowforge.workflow.dto.WorkflowRequest;
import com.flowforge.workflow.dto.WorkflowValidationResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping(AppConstants.API_V1_PREFIX + "/ai")
@RequiredArgsConstructor
public class AiCopilotController {

    private final AiWorkflowService aiWorkflowService;
    private final AiRequestService aiRequestService;
    private final AiAnalyticsService aiAnalyticsService;
    private final AiChatService aiChatService;
    private final AiUsageService aiUsageService;

    @PostMapping("/workflows/generate")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ResponseEntity<ApiResponse<AiWorkflowDraftResponse>> generateWorkflow(
        @AuthenticationPrincipal CustomUserDetails principal,
        @Valid @RequestBody GenerateWorkflowAiRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            "AI workflow draft generated for review",
            aiWorkflowService.generateWorkflow(principal, request)
        ));
    }

    @PostMapping("/workflows/modify")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ResponseEntity<ApiResponse<AiWorkflowModifyResponse>> modifyWorkflow(
        @AuthenticationPrincipal CustomUserDetails principal,
        @Valid @RequestBody ModifyWorkflowAiRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            "AI workflow modification preview generated",
            aiWorkflowService.modifyWorkflow(principal, request)
        ));
    }

    @PostMapping("/workflows/explain")
    public ResponseEntity<ApiResponse<AiWorkflowExplanationResponse>> explainWorkflow(
        @AuthenticationPrincipal CustomUserDetails principal,
        @Valid @RequestBody ExplainWorkflowAiRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            "Workflow explanation generated",
            aiWorkflowService.explainWorkflow(principal, request)
        ));
    }

    @PostMapping("/workflows/validate")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ResponseEntity<ApiResponse<WorkflowValidationResponse>> validateWorkflow(
        @AuthenticationPrincipal CustomUserDetails principal,
        @RequestBody WorkflowRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            "Workflow draft validated",
            aiWorkflowService.validateDraft(principal, request)
        ));
    }

    @PostMapping("/requests/{requestId}/summarize")
    public ResponseEntity<ApiResponse<AiRequestSummaryResponse>> summarizeRequest(
        @AuthenticationPrincipal CustomUserDetails principal,
        @PathVariable UUID requestId
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            "AI request summary generated",
            aiRequestService.summarizeRequest(principal, requestId)
        ));
    }

    @PostMapping("/requests/{requestId}/assist")
    public ResponseEntity<ApiResponse<AiRequestSummaryResponse>> assistRequestTask(
        @AuthenticationPrincipal CustomUserDetails principal,
        @PathVariable UUID requestId,
        @RequestParam(required = false) UUID taskId
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            "AI approval assistance generated",
            aiRequestService.assistTask(principal, requestId, taskId)
        ));
    }

    @PostMapping("/analytics/insights")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ResponseEntity<ApiResponse<AiAnalyticsInsightResponse>> analyticsInsights(
        @AuthenticationPrincipal CustomUserDetails principal,
        @Valid @RequestBody AiAnalyticsQuestionRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            "AI analytics insights generated",
            aiAnalyticsService.generateInsights(principal, request)
        ));
    }

    @PostMapping("/chat")
    public ResponseEntity<ApiResponse<AiChatResponse>> chat(
        @AuthenticationPrincipal CustomUserDetails principal,
        @Valid @RequestBody AiChatRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            "AI response generated",
            aiChatService.chat(principal, request)
        ));
    }

    @GetMapping("/conversations")
    public ResponseEntity<ApiResponse<Page<AiConversationDto>>> listConversations(
        @AuthenticationPrincipal CustomUserDetails principal,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size
    ) {
        Pageable pageable = PaginationUtils.buildPageable(
            page, size, "updatedAt", "desc", Map.of("updatedAt", "updatedAt"), "updatedAt", Sort.Direction.DESC
        );
        return ResponseEntity.ok(ApiResponse.ok(
            "AI conversations retrieved",
            aiChatService.listConversations(principal, pageable)
        ));
    }

    @GetMapping("/conversations/{id}")
    public ResponseEntity<ApiResponse<AiConversationDto>> getConversation(
        @AuthenticationPrincipal CustomUserDetails principal,
        @PathVariable UUID id
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            "AI conversation retrieved",
            aiChatService.getConversation(principal, id)
        ));
    }

    @GetMapping("/conversations/{id}/messages")
    public ResponseEntity<ApiResponse<Page<AiMessageDto>>> getMessages(
        @AuthenticationPrincipal CustomUserDetails principal,
        @PathVariable UUID id,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "50") int size
    ) {
        Pageable pageable = PaginationUtils.buildPageable(
            page, size, "createdAt", "asc", Map.of("createdAt", "createdAt"), "createdAt", Sort.Direction.ASC
        );
        return ResponseEntity.ok(ApiResponse.ok(
            "AI messages retrieved",
            aiChatService.getMessages(principal, id, pageable)
        ));
    }

    @DeleteMapping("/conversations/{id}")
    public ResponseEntity<ApiResponse<Void>> deleteConversation(
        @AuthenticationPrincipal CustomUserDetails principal,
        @PathVariable UUID id
    ) {
        aiChatService.deleteConversation(principal, id);
        return ResponseEntity.ok(ApiResponse.ok("AI conversation deleted", null));
    }

    @GetMapping("/usage")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<Page<AiUsageLogDto>>> getUsageLogs(
        @AuthenticationPrincipal CustomUserDetails principal,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size
    ) {
        Pageable pageable = PaginationUtils.buildPageable(
            page, size, "createdAt", "desc", Map.of("createdAt", "createdAt"), "createdAt", Sort.Direction.DESC
        );
        return ResponseEntity.ok(ApiResponse.ok(
            "AI usage logs retrieved",
            aiUsageService.getUsageLogs(principal.getOrganizationId(), pageable)
        ));
    }

    @GetMapping("/usage/analytics")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<AiUsageSummaryResponse>> getUsageAnalytics(
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            "AI usage analytics retrieved",
            aiUsageService.getUsageAnalytics(principal.getOrganizationId())
        ));
    }

    @GetMapping("/status")
    public ResponseEntity<ApiResponse<AiStatusResponse>> getStatus() {
        return ResponseEntity.ok(ApiResponse.ok(
            "AI Copilot status retrieved",
            aiUsageService.getStatus()
        ));
    }
}
