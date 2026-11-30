package com.flowforge.approval;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.flowforge.approval.dto.ApproveTaskRequest;
import com.flowforge.approval.dto.DelegateTaskRequest;
import com.flowforge.approval.dto.RejectTaskRequest;
import com.flowforge.approval.dto.RequestInfoRequest;
import com.flowforge.approval.dto.ResubmitRequestDto;
import com.flowforge.approval.dto.SendBackRequest;
import com.flowforge.department.Department;
import com.flowforge.department.DepartmentRepository;
import com.flowforge.department.DepartmentStatus;
import com.flowforge.organization.Organization;
import com.flowforge.organization.OrganizationRepository;
import com.flowforge.organization.OrganizationStatus;
import com.flowforge.request.dto.CancelRequestDto;
import com.flowforge.request.dto.CreateRequestDto;
import com.flowforge.user.Role;
import com.flowforge.user.RoleName;
import com.flowforge.user.RoleRepository;
import com.flowforge.user.User;
import com.flowforge.user.UserRepository;
import com.flowforge.workflow.ApprovalPolicy;
import com.flowforge.workflow.AssigneeType;
import com.flowforge.workflow.ConditionFieldType;
import com.flowforge.workflow.ConditionLogic;
import com.flowforge.workflow.ConditionOperator;
import com.flowforge.workflow.FormFieldType;
import com.flowforge.workflow.StepType;
import com.flowforge.workflow.TransitionRouteType;
import com.flowforge.workflow.dto.ConditionGroupDto;
import com.flowforge.workflow.dto.ConditionRuleDto;
import com.flowforge.workflow.dto.FormDefinitionDto;
import com.flowforge.workflow.dto.FormFieldDto;
import com.flowforge.workflow.dto.SlaConfigDto;
import com.flowforge.workflow.dto.WorkflowRequest;
import com.flowforge.workflow.dto.WorkflowStepDto;
import com.flowforge.workflow.dto.WorkflowTransitionDto;
import org.hamcrest.Matcher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.lang.NonNull;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class ApprovalEngineIntegrationTest {

    private static final String TEST_PASSWORD = "Password@1234";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private OrganizationRepository organizationRepository;
    @Autowired private DepartmentRepository departmentRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    private Organization acmeOrg;
    private Organization betaOrg;
    private Department engDept;

    private User approver1;
    private User approver2;
    private User inactiveUser;

    private String adminToken;
    private String managerToken;
    private String approver1Token;
    private String approver2Token;
    private String requesterToken;
    private String betaAdminToken;

    @BeforeEach
    void setUp() throws Exception {
        acmeOrg = createOrganization("Acme Phase8", "acme-phase8");
        betaOrg = createOrganization("Beta Phase8", "beta-phase8");

        engDept = new Department();
        engDept.setOrganization(acmeOrg);
        engDept.setName("Engineering");
        engDept.setCode("ENG");
        engDept.setStatus(DepartmentStatus.ACTIVE);
        engDept = departmentRepository.save(Objects.requireNonNull(engDept));

        createUser(acmeOrg, engDept, "Acme Admin", "admin@acme-p8.test", RoleName.ADMIN, true);
        createUser(acmeOrg, engDept, "Acme Manager", "manager@acme-p8.test", RoleName.MANAGER, true);
        approver1 = createUser(acmeOrg, engDept, "Approver One", "approver1@acme-p8.test", RoleName.APPROVER, true);
        approver2 = createUser(acmeOrg, engDept, "Approver Two", "approver2@acme-p8.test", RoleName.APPROVER, true);
        createUser(acmeOrg, engDept, "Acme Requester", "requester@acme-p8.test", RoleName.REQUESTER, true);
        inactiveUser = createUser(acmeOrg, engDept, "Inactive User", "inactive@acme-p8.test", RoleName.APPROVER, false);
        createUser(betaOrg, null, "Beta Admin", "admin@beta-p8.test", RoleName.ADMIN, true);

        adminToken = login("admin@acme-p8.test");
        managerToken = login("manager@acme-p8.test");
        approver1Token = login("approver1@acme-p8.test");
        approver2Token = login("approver2@acme-p8.test");
        requesterToken = login("requester@acme-p8.test");
        betaAdminToken = login("admin@beta-p8.test");
    }

    @Test
    void singleApproveAdvancesMultiStepWorkflowAndEnforcesInternalComments() throws Exception {
        UUID wfId = createTwoStepConditionalWorkflow(adminToken);

        MvcResult created = mockMvc.perform(post("/api/v1/requests")
                .header("Authorization", "Bearer " + requesterToken)
                .contentType(jsonMediaType())
                .content(toJson(new CreateRequestDto(
                    wfId, engDept.getId(), "Server Upgrade", null,
                    Map.of("amount", 60000, "reason", "GPU cluster"), false, null
                ))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.status").value("WAITING_FOR_APPROVAL"))
            .andReturn();

        UUID requestId = extractId(created);
        UUID task1Id = extractFirstTaskId(created);

        // Unauthorized user (requester) cannot approve -> 403
        mockMvc.perform(post("/api/v1/tasks/" + task1Id + "/approve")
                .header("Authorization", "Bearer " + requesterToken)
                .contentType(jsonMediaType())
                .content(toJson(new ApproveTaskRequest("Self attempt", false))))
            .andExpect(status().isForbidden());

        // Cross-org admin cannot approve -> 404
        mockMvc.perform(post("/api/v1/tasks/" + task1Id + "/approve")
                .header("Authorization", "Bearer " + betaAdminToken)
                .contentType(jsonMediaType())
                .content(toJson(new ApproveTaskRequest("Cross org", false))))
            .andExpect(status().isNotFound());

        // Approver 1 approves step 1 with internalOnly=true -> advances through CONDITION (> 50000) to step 2!
        mockMvc.perform(post("/api/v1/tasks/" + task1Id + "/approve")
                .header("Authorization", "Bearer " + approver1Token)
                .contentType(jsonMediaType())
                .content(toJson(new ApproveTaskRequest("Internal risk note", true))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.policyStatus").value("SATISFIED"));

        // Duplicate approval on completed task fails -> 400
        mockMvc.perform(post("/api/v1/tasks/" + task1Id + "/approve")
                .header("Authorization", "Bearer " + approver1Token)
                .contentType(jsonMediaType())
                .content(toJson(new ApproveTaskRequest("Again", false))))
            .andExpect(status().isBadRequest());

        // Request should now be at step 2 ("Director Approval") with a new open task
        MvcResult reqDetail = mockMvc.perform(get("/api/v1/requests/" + requestId)
                .header("Authorization", "Bearer " + requesterToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("WAITING_FOR_APPROVAL"))
            .andExpect(jsonPath("$.data.currentStepKey").value("director_approval"))
            .andExpect(jsonPath("$.data.tasks", nnHasSize(2)))
            .andReturn();

        // Requester does NOT see internalOnly approval record
        mockMvc.perform(get("/api/v1/requests/" + requestId + "/approval-history")
                .header("Authorization", "Bearer " + requesterToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data", nnHasSize(0)));

        // Manager DOES see internalOnly approval record
        mockMvc.perform(get("/api/v1/requests/" + requestId + "/approval-history")
                .header("Authorization", "Bearer " + managerToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data", nnHasSize(1)));

        // Manager approves step 2 -> workflow completes!
        JsonNode tasksNode = objectMapper.readTree(reqDetail.getResponse().getContentAsString())
            .path("data").path("tasks");
        UUID task2Id = UUID.fromString(tasksNode.get(1).path("id").asText());

        mockMvc.perform(post("/api/v1/tasks/" + task2Id + "/approve")
                .header("Authorization", "Bearer " + managerToken)
                .contentType(jsonMediaType())
                .content(toJson(new ApproveTaskRequest("Director approved", false))))
            .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/requests/" + requestId)
                .header("Authorization", "Bearer " + requesterToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("COMPLETED"));
    }

    @Test
    void rejectionRequiresReasonAndCancelsRemainingTasks() throws Exception {
        UUID wfId = createSinglePolicyWorkflow(adminToken, "Reject Flow", ApprovalPolicy.PARALLEL, true);

        MvcResult created = mockMvc.perform(post("/api/v1/requests")
                .header("Authorization", "Bearer " + requesterToken)
                .contentType(jsonMediaType())
                .content(toJson(new CreateRequestDto(
                    wfId, engDept.getId(), "Hardware Purchase", null,
                    Map.of("amount", 5000, "reason", "Monitor"), false, null
                ))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.tasks", nnHasSize(2)))
            .andReturn();

        UUID requestId = extractId(created);
        UUID task1Id = extractFirstTaskId(created);

        // Blank reason -> 400
        mockMvc.perform(post("/api/v1/tasks/" + task1Id + "/reject")
                .header("Authorization", "Bearer " + approver1Token)
                .contentType(jsonMediaType())
                .content(toJson(new RejectTaskRequest("   ", null, false))))
            .andExpect(status().isBadRequest());

        // Valid rejection -> request REJECTED, sibling task CANCELLED
        mockMvc.perform(post("/api/v1/tasks/" + task1Id + "/reject")
                .header("Authorization", "Bearer " + approver1Token)
                .contentType(jsonMediaType())
                .content(toJson(new RejectTaskRequest("Over budget", "Try next quarter", false))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.policyStatus").value("REJECTED"));

        mockMvc.perform(get("/api/v1/requests/" + requestId)
                .header("Authorization", "Bearer " + requesterToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("REJECTED"))
            .andExpect(jsonPath("$.data.tasks[1].status").value("CANCELLED"));
    }

    @Test
    void sendBackAndResubmissionPreservesRevisionsAndResumesWorkflow() throws Exception {
        UUID wfId = createSinglePolicyWorkflow(adminToken, "SendBack Flow", ApprovalPolicy.ANY_ONE, true);

        MvcResult created = mockMvc.perform(post("/api/v1/requests")
                .header("Authorization", "Bearer " + requesterToken)
                .contentType(jsonMediaType())
                .content(toJson(new CreateRequestDto(
                    wfId, engDept.getId(), "Travel Reimbursement", null,
                    Map.of("amount", 1200, "reason", "Flight"), false, null
                ))))
            .andExpect(status().isCreated())
            .andReturn();

        UUID requestId = extractId(created);
        UUID task1Id = extractFirstTaskId(created);

        // Send back
        mockMvc.perform(post("/api/v1/tasks/" + task1Id + "/send-back")
                .header("Authorization", "Bearer " + approver1Token)
                .contentType(jsonMediaType())
                .content(toJson(new SendBackRequest("Include flight invoice number", null))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.policyStatus").value("SENT_BACK"));

        mockMvc.perform(get("/api/v1/requests/" + requestId)
                .header("Authorization", "Bearer " + requesterToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("CHANGES_REQUESTED"));

        // Resubmit with corrected form data
        MvcResult resubmitted = mockMvc.perform(post("/api/v1/requests/" + requestId + "/resubmit")
                .header("Authorization", "Bearer " + requesterToken)
                .contentType(jsonMediaType())
                .content(toJson(new ResubmitRequestDto(
                    Map.of("amount", 1200, "reason", "Flight #INV-992"),
                    "Added invoice number"
                ))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("WAITING_FOR_APPROVAL"))
            .andExpect(jsonPath("$.data.formData.reason").value("Flight #INV-992"))
            .andExpect(jsonPath("$.data.tasks", nnHasSize(2)))
            .andReturn();

        // Revision history has 2 snapshots (before send-back + resubmit)
        mockMvc.perform(get("/api/v1/requests/" + requestId + "/revisions")
                .header("Authorization", "Bearer " + requesterToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data", nnHasSize(2)));

        // New task can now be approved -> COMPLETED
        JsonNode tasks = objectMapper.readTree(resubmitted.getResponse().getContentAsString())
            .path("data").path("tasks");
        UUID newTaskId = UUID.fromString(tasks.get(1).path("id").asText());

        mockMvc.perform(post("/api/v1/tasks/" + newTaskId + "/approve")
                .header("Authorization", "Bearer " + approver1Token)
                .contentType(jsonMediaType())
                .content(toJson(new ApproveTaskRequest("Looks good now", false))))
            .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/requests/" + requestId)
                .header("Authorization", "Bearer " + requesterToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("COMPLETED"));
    }

    @Test
    void requestInformationCreatesRequesterTaskAndResumesOnResubmit() throws Exception {
        UUID wfId = createSinglePolicyWorkflow(adminToken, "Info Flow", ApprovalPolicy.ANY_ONE, true);

        MvcResult created = mockMvc.perform(post("/api/v1/requests")
                .header("Authorization", "Bearer " + requesterToken)
                .contentType(jsonMediaType())
                .content(toJson(new CreateRequestDto(
                    wfId, engDept.getId(), "Software License", null,
                    Map.of("amount", 500, "reason", "IDE"), false, null
                ))))
            .andExpect(status().isCreated())
            .andReturn();

        UUID requestId = extractId(created);
        UUID task1Id = extractFirstTaskId(created);

        mockMvc.perform(post("/api/v1/tasks/" + task1Id + "/request-information")
                .header("Authorization", "Bearer " + approver1Token)
                .contentType(jsonMediaType())
                .content(toJson(new RequestInfoRequest("Which team will use this?", null))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.policyStatus").value("PAUSED_FOR_INFO"));

        // Requester now sees an ACTION_REQUIRED task in their inbox
        mockMvc.perform(get("/api/v1/tasks/my-inbox")
                .header("Authorization", "Bearer " + requesterToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.items", nnHasSize(1)))
            .andExpect(jsonPath("$.data.items[0].taskType").value("ACTION_REQUIRED"));

        // Requester submits info -> resumes WAITING_FOR_APPROVAL and completes ACTION_REQUIRED task
        mockMvc.perform(post("/api/v1/requests/" + requestId + "/resubmit")
                .header("Authorization", "Bearer " + requesterToken)
                .contentType(jsonMediaType())
                .content(toJson(new ResubmitRequestDto(Map.of("reason", "IDE for Platform team"), "Clarified team"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("WAITING_FOR_APPROVAL"));

        mockMvc.perform(post("/api/v1/tasks/" + task1Id + "/approve")
                .header("Authorization", "Bearer " + approver1Token)
                .contentType(jsonMediaType())
                .content(toJson(new ApproveTaskRequest("Approved", false))))
            .andExpect(status().isOk());
    }

    @Test
    void sequentialAndAllApproversAndDelegationWorkAccurately() throws Exception {
        // SEQUENTIAL workflow: requires approver1 then approver2
        UUID seqWfId = createSinglePolicyWorkflow(adminToken, "Sequential Flow", ApprovalPolicy.SEQUENTIAL, true);

        MvcResult seqRes = mockMvc.perform(post("/api/v1/requests")
                .header("Authorization", "Bearer " + requesterToken)
                .contentType(jsonMediaType())
                .content(toJson(new CreateRequestDto(
                    seqWfId, engDept.getId(), "Sequential Item", null,
                    Map.of("amount", 800, "reason", "Chair"), false, null
                ))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.tasks", nnHasSize(1)))
            .andReturn();

        UUID seqReqId = extractId(seqRes);
        UUID seqTask1Id = extractFirstTaskId(seqRes);

        // Self-delegation -> 400; Inactive delegate -> 400
        mockMvc.perform(post("/api/v1/tasks/" + seqTask1Id + "/delegate")
                .header("Authorization", "Bearer " + approver1Token)
                .contentType(jsonMediaType())
                .content(toJson(new DelegateTaskRequest(approver1.getId(), "Self"))))
            .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/tasks/" + seqTask1Id + "/delegate")
                .header("Authorization", "Bearer " + approver1Token)
                .contentType(jsonMediaType())
                .content(toJson(new DelegateTaskRequest(inactiveUser.getId(), "Inactive"))))
            .andExpect(status().isBadRequest());

        // Approver 1 approves -> policy still PENDING, task 2 created for Approver 2
        mockMvc.perform(post("/api/v1/tasks/" + seqTask1Id + "/approve")
                .header("Authorization", "Bearer " + approver1Token)
                .contentType(jsonMediaType())
                .content(toJson(new ApproveTaskRequest("Step 1 of 2", false))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.policyStatus").value("PENDING"))
            .andExpect(jsonPath("$.data.approvedCount").value(1));

        MvcResult afterFirst = mockMvc.perform(get("/api/v1/requests/" + seqReqId)
                .header("Authorization", "Bearer " + requesterToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("WAITING_FOR_APPROVAL"))
            .andExpect(jsonPath("$.data.tasks", nnHasSize(2)))
            .andReturn();

        UUID seqTask2Id = UUID.fromString(
            objectMapper.readTree(afterFirst.getResponse().getContentAsString())
                .path("data").path("tasks").get(1).path("id").asText()
        );

        // Approver 2 delegates to Approver 1 -> Approver 1 approves -> COMPLETED!
        mockMvc.perform(post("/api/v1/tasks/" + seqTask2Id + "/delegate")
                .header("Authorization", "Bearer " + approver2Token)
                .contentType(jsonMediaType())
                .content(toJson(new DelegateTaskRequest(approver1.getId(), "Out of office"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.delegations", nnHasSize(1)));

        mockMvc.perform(post("/api/v1/tasks/" + seqTask2Id + "/approve")
                .header("Authorization", "Bearer " + approver1Token)
                .contentType(jsonMediaType())
                .content(toJson(new ApproveTaskRequest("Step 2 of 2", false))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.policyStatus").value("SATISFIED"));

        mockMvc.perform(get("/api/v1/requests/" + seqReqId)
                .header("Authorization", "Bearer " + requesterToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("COMPLETED"));

        // Cancelled request cannot be approved
        MvcResult cancelRes = mockMvc.perform(post("/api/v1/requests")
                .header("Authorization", "Bearer " + requesterToken)
                .contentType(jsonMediaType())
                .content(toJson(new CreateRequestDto(
                    seqWfId, engDept.getId(), "Cancel Target", null,
                    Map.of("amount", 100, "reason", "Test"), false, null
                ))))
            .andExpect(status().isCreated())
            .andReturn();
        UUID cancelReqId = extractId(cancelRes);
        UUID cancelTaskId = extractFirstTaskId(cancelRes);

        mockMvc.perform(post("/api/v1/requests/" + cancelReqId + "/cancel")
                .header("Authorization", "Bearer " + requesterToken)
                .contentType(jsonMediaType())
                .content(toJson(new CancelRequestDto("Cancelled"))))
            .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/tasks/" + cancelTaskId + "/approve")
                .header("Authorization", "Bearer " + approver1Token)
                .contentType(jsonMediaType())
                .content(toJson(new ApproveTaskRequest("Too late", false))))
            .andExpect(status().isBadRequest());
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private UUID createSinglePolicyWorkflow(
        String token,
        String name,
        ApprovalPolicy policy,
        boolean allowDelegation
    ) throws Exception {
        Map<String, Object> config = policy == ApprovalPolicy.ANY_ONE
            ? Map.of("allowSelfApproval", false)
            : Map.of("approverUserIds", List.of(approver1.getId().toString(), approver2.getId().toString()));

        WorkflowRequest req = new WorkflowRequest(
            name, null, "Phase 8 test workflow", "Finance",
            new SlaConfigDto(24, 4, true),
            new FormDefinitionDto(null, "Form", null, List.of(
                new FormFieldDto(null, "amount", "Amount", FormFieldType.NUMBER, null, null, null, true, List.of(), null, 0),
                new FormFieldDto(null, "reason", "Reason", FormFieldType.TEXT, null, null, null, true, List.of(), null, 1)
            )),
            List.of(
                new WorkflowStepDto(null, "start", "Start", null, StepType.START, 0, null, null, null, null, null, null, true, true, null, 0, 0),
                new WorkflowStepDto(null, "approval_1", "Approval", null, StepType.APPROVAL, 1,
                    AssigneeType.USER, RoleName.APPROVER, approver1.getId(), null, policy, 24, true, allowDelegation, config, 0, 120),
                new WorkflowStepDto(null, "end", "End", null, StepType.END, 2, null, null, null, null, null, null, true, true, null, 0, 240)
            ),
            List.of(
                new WorkflowTransitionDto(null, "start", "approval_1", "Go", TransitionRouteType.NEXT, null, 0),
                new WorkflowTransitionDto(null, "approval_1", "end", "Done", TransitionRouteType.NEXT, null, 0)
            )
        );

        MvcResult created = mockMvc.perform(post("/api/v1/workflows")
                .header("Authorization", "Bearer " + token)
                .contentType(jsonMediaType())
                .content(toJson(req)))
            .andExpect(status().isCreated())
            .andReturn();
        UUID wfId = extractId(created);

        mockMvc.perform(post("/api/v1/workflows/" + wfId + "/publish")
                .header("Authorization", "Bearer " + token))
            .andExpect(status().isOk());
        return wfId;
    }

    private UUID createTwoStepConditionalWorkflow(String token) throws Exception {
        ConditionGroupDto highAmount = new ConditionGroupDto(
            ConditionLogic.AND,
            List.of(new ConditionRuleDto("amount", ConditionFieldType.NUMBER, ConditionOperator.GREATER_THAN, "50000"))
        );

        WorkflowRequest req = new WorkflowRequest(
            "Two Step Purchase", null, "Approval -> Condition -> Director", "Procurement",
            new SlaConfigDto(24, 4, true),
            new FormDefinitionDto(null, "Form", null, List.of(
                new FormFieldDto(null, "amount", "Amount", FormFieldType.NUMBER, null, null, null, true, List.of(), null, 0),
                new FormFieldDto(null, "reason", "Reason", FormFieldType.TEXT, null, null, null, true, List.of(), null, 1)
            )),
            List.of(
                new WorkflowStepDto(null, "start", "Start", null, StepType.START, 0, null, null, null, null, null, null, true, true, null, 0, 0),
                new WorkflowStepDto(null, "mgr_review", "Manager Review", null, StepType.APPROVAL, 1,
                    AssigneeType.USER, RoleName.APPROVER, approver1.getId(), null, ApprovalPolicy.ANY_ONE, 24, true, true, null, 0, 100),
                new WorkflowStepDto(null, "check_amount", "Amount Check", null, StepType.CONDITION, 2,
                    null, null, null, null, null, null, true, true, null, 0, 200),
                new WorkflowStepDto(null, "director_approval", "Director Approval", null, StepType.APPROVAL, 3,
                    AssigneeType.ROLE, RoleName.MANAGER, null, null, ApprovalPolicy.ANY_ONE, 24, true, true, null, 0, 300),
                new WorkflowStepDto(null, "end", "End", null, StepType.END, 4, null, null, null, null, null, null, true, true, null, 0, 400)
            ),
            List.of(
                new WorkflowTransitionDto(null, "start", "mgr_review", "Submit", TransitionRouteType.NEXT, null, 0),
                new WorkflowTransitionDto(null, "mgr_review", "check_amount", "Reviewed", TransitionRouteType.NEXT, null, 0),
                new WorkflowTransitionDto(null, "check_amount", "director_approval", "> 50000", TransitionRouteType.CONDITION_TRUE, highAmount, 0),
                new WorkflowTransitionDto(null, "check_amount", "end", "<= 50000", TransitionRouteType.CONDITION_FALSE, null, 1),
                new WorkflowTransitionDto(null, "director_approval", "end", "Final", TransitionRouteType.NEXT, null, 0)
            )
        );

        MvcResult created = mockMvc.perform(post("/api/v1/workflows")
                .header("Authorization", "Bearer " + token)
                .contentType(jsonMediaType())
                .content(toJson(req)))
            .andExpect(status().isCreated())
            .andReturn();
        UUID wfId = extractId(created);

        mockMvc.perform(post("/api/v1/workflows/" + wfId + "/publish")
                .header("Authorization", "Bearer " + token))
            .andExpect(status().isOk());
        return wfId;
    }

    private Organization createOrganization(String name, String slug) {
        Organization org = new Organization();
        org.setName(name);
        org.setSlug(slug);
        org.setStatus(OrganizationStatus.ACTIVE);
        return organizationRepository.save(org);
    }

    private User createUser(
        Organization org,
        Department dept,
        String fullName,
        String email,
        RoleName roleName,
        boolean active
    ) {
        Role role = roleRepository.findByName(roleName).orElseThrow();
        User user = new User();
        user.setOrganization(org);
        user.setDepartment(dept);
        user.setFullName(fullName);
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(TEST_PASSWORD));
        user.setActive(active);
        user.setRoles(Set.of(role));
        return userRepository.save(user);
    }

    private String login(String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                .contentType(jsonMediaType())
                .content(toJson(Map.of("email", email, "password", TEST_PASSWORD))))
            .andExpect(status().isOk())
            .andReturn();
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString());
        return root.path("data").path("accessToken").asText();
    }

    private UUID extractId(MvcResult result) throws Exception {
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString());
        return UUID.fromString(root.path("data").path("id").asText());
    }

    private UUID extractFirstTaskId(MvcResult result) throws Exception {
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString());
        return UUID.fromString(root.path("data").path("tasks").get(0).path("id").asText());
    }

    @SuppressWarnings("null")
    private @NonNull MediaType jsonMediaType() {
        return MediaType.APPLICATION_JSON;
    }

    @SuppressWarnings("null")
    private @NonNull String toJson(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }

    private static @NonNull Matcher<Collection<?>> nnHasSize(int size) {
        return Objects.requireNonNull(hasSize(size));
    }
}
