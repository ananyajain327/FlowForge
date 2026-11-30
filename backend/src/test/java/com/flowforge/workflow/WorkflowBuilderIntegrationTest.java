package com.flowforge.workflow;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.flowforge.common.util.NullSafe;
import com.flowforge.organization.Organization;
import com.flowforge.organization.OrganizationRepository;
import com.flowforge.organization.OrganizationStatus;
import com.flowforge.user.Role;
import com.flowforge.user.RoleName;
import com.flowforge.user.RoleRepository;
import com.flowforge.user.User;
import com.flowforge.user.UserRepository;
import com.flowforge.workflow.dto.ConditionGroupDto;
import com.flowforge.workflow.dto.ConditionRuleDto;
import com.flowforge.workflow.dto.FieldValidationDto;
import com.flowforge.workflow.dto.FormDefinitionDto;
import com.flowforge.workflow.dto.FormFieldDto;
import com.flowforge.workflow.dto.SlaConfigDto;
import com.flowforge.workflow.dto.UpdateWorkflowStatusRequest;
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

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class WorkflowBuilderIntegrationTest {

    private static final String TEST_PASSWORD = "Password@1234";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private OrganizationRepository organizationRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    private Organization acmeOrg;
    private Organization betaOrg;

    private String acmeAdminToken;
    private String acmeManagerToken;
    private String acmeRequesterToken;
    private String betaAdminToken;

    @BeforeEach
    void setUp() throws Exception {
        acmeOrg = createOrganization("Acme Corp", "acme-phase5");
        betaOrg = createOrganization("Beta Corp", "beta-phase5");

        createUser(acmeOrg, "Acme Admin", "admin@acme-p5.test", RoleName.ADMIN);
        createUser(acmeOrg, "Acme Manager", "manager@acme-p5.test", RoleName.MANAGER);
        createUser(acmeOrg, "Acme Requester", "requester@acme-p5.test", RoleName.REQUESTER);
        createUser(betaOrg, "Beta Admin", "admin@beta-p5.test", RoleName.ADMIN);

        acmeAdminToken = login("admin@acme-p5.test");
        acmeManagerToken = login("manager@acme-p5.test");
        acmeRequesterToken = login("requester@acme-p5.test");
        betaAdminToken = login("admin@beta-p5.test");
    }

    @Test
    void workflowCrudSearchFilteringAndDashboardMetricsWork() throws Exception {
        WorkflowRequest purchaseDraft = buildPurchaseWorkflowRequest("Purchase Approval", "PURCHASE_V1");

        MvcResult createResult = mockMvc.perform(post("/api/v1/workflows")
                .header("Authorization", "Bearer " + acmeAdminToken)
                .contentType(jsonMediaType())
                .content(toJson(purchaseDraft)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.name").value("Purchase Approval"))
            .andExpect(jsonPath("$.data.code").value("PURCHASE_V1"))
            .andExpect(jsonPath("$.data.status").value("DRAFT"))
            .andExpect(jsonPath("$.data.currentVersionNumber").value(1))
            .andExpect(jsonPath("$.data.activeVersion.steps", nnHasSize(5)))
            .andExpect(jsonPath("$.data.activeVersion.transitions", nnHasSize(5)))
            .andExpect(jsonPath("$.data.activeVersion.form.fields", nnHasSize(3)))
            .andReturn();

        String purchaseId = readDataField(createResult, "id");

        WorkflowRequest leaveDraft = buildSimpleApprovalRequest("Employee Leave", "LEAVE_STD", "HR & Leave");
        mockMvc.perform(post("/api/v1/workflows")
                .header("Authorization", "Bearer " + acmeAdminToken)
                .contentType(jsonMediaType())
                .content(toJson(leaveDraft)))
            .andExpect(status().isCreated());

        // Search and category/status filter
        mockMvc.perform(get("/api/v1/workflows")
                .param("search", "Purchase")
                .param("category", "Procurement")
                .param("status", "DRAFT")
                .param("page", "0")
                .param("size", "10")
                .header("Authorization", "Bearer " + acmeAdminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.totalElements").value(1))
            .andExpect(jsonPath("$.data.items[0].code").value("PURCHASE_V1"));

        // Fetch single workflow details
        mockMvc.perform(get("/api/v1/workflows/{id}", purchaseId)
                .header("Authorization", "Bearer " + acmeAdminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.id").value(purchaseId))
            .andExpect(jsonPath("$.data.activeVersion.slaConfig.defaultTargetHours").value(48));

        // Dashboard KPIs accessible by ADMIN and MANAGER
        mockMvc.perform(get("/api/v1/workflows/dashboard")
                .header("Authorization", "Bearer " + acmeManagerToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.totalWorkflows").value(2))
            .andExpect(jsonPath("$.data.draftWorkflows").value(2))
            .andExpect(jsonPath("$.data.publishedWorkflows").value(0))
            .andExpect(jsonPath("$.data.categories", nnHasItem("Procurement")));

        // Delete draft deletes cleanly
        mockMvc.perform(delete("/api/v1/workflows/{id}", purchaseId)
                .header("Authorization", "Bearer " + acmeAdminToken))
            .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/workflows/{id}", purchaseId)
                .header("Authorization", "Bearer " + acmeAdminToken))
            .andExpect(status().isNotFound());
    }

    @Test
    void publishBlocksInvalidWorkflowsAndPassesValidConditionFlow() throws Exception {
        // Duplicate form field keys are rejected immediately at save time
        WorkflowRequest duplicateFieldReq = new WorkflowRequest(
            "Duplicate Field Flow",
            "DUP_FIELD_FLOW",
            "Duplicate field key guard",
            "Finance",
            new SlaConfigDto(24, 4, false),
            new FormDefinitionDto(
                null,
                "Dup Form",
                null,
                List.of(
                    new FormFieldDto(null, "amount", "Amount", FormFieldType.NUMBER, null, null, null, true, List.of(), null, 1),
                    new FormFieldDto(null, "amount", "Duplicate Amount", FormFieldType.TEXT, null, null, null, false, List.of(), null, 2)
                )
            ),
            List.of(startStep("start", 1), endStep("end", 2)),
            List.of(nextTransition("start", "end", 1))
        );
        mockMvc.perform(post("/api/v1/workflows")
                .header("Authorization", "Bearer " + acmeAdminToken)
                .contentType(jsonMediaType())
                .content(toJson(duplicateFieldReq)))
            .andExpect(status().isBadRequest());

        // Invalid workflow: unsafe script expression, missing ELSE, bad min/max, missing select options, loop + orphan
        WorkflowRequest invalidRequest = new WorkflowRequest(
            "Broken Routing Flow",
            "BROKEN_FLOW",
            "Should fail comprehensive graph & schema validation",
            "Finance",
            new SlaConfigDto(24, 30, true),
            new FormDefinitionDto(
                null,
                "Broken Form",
                null,
                List.of(
                    new FormFieldDto(null, "amount", "Amount", FormFieldType.NUMBER, null, null, null, true, List.of(),
                        new FieldValidationDto(500.0, 100.0, null, null, null, null), 1),
                    new FormFieldDto(null, "priority_select", "Priority", FormFieldType.SELECT, null, null, null, true, List.of(), null, 2)
                )
            ),
            List.of(
                startStep("start", 1),
                conditionStep("cond_1", "Amount Check", 2),
                approvalRoleStep("app_1", "Finance Review", RoleName.APPROVER, 3),
                approvalRoleStep("orphan_step", "Orphan Approval", RoleName.MANAGER, 4),
                endStep("end", 5)
            ),
            List.of(
                nextTransition("start", "cond_1", 1),
                new WorkflowTransitionDto(
                    null, "cond_1", "app_1", "Unsafe IF", TransitionRouteType.CONDITION_TRUE,
                    new ConditionGroupDto(ConditionLogic.AND, List.of(
                        new ConditionRuleDto("amount", ConditionFieldType.NUMBER, ConditionOperator.GREATER_THAN, "eval(1)"),
                        new ConditionRuleDto("unknown_field", ConditionFieldType.TEXT, ConditionOperator.EQUALS, "abc")
                    )),
                    1
                ),
                // Circular loop app_1 -> cond_1
                nextTransition("app_1", "cond_1", 1),
                nextTransition("app_1", "end", 2)
            )
        );

        MvcResult createBroken = mockMvc.perform(post("/api/v1/workflows")
                .header("Authorization", "Bearer " + acmeAdminToken)
                .contentType(jsonMediaType())
                .content(toJson(invalidRequest)))
            .andExpect(status().isCreated())
            .andReturn();

        String brokenId = readDataField(createBroken, "id");

        // Validate reports structured errors
        mockMvc.perform(post("/api/v1/workflows/{id}/validate", brokenId)
                .header("Authorization", "Bearer " + acmeAdminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.valid").value(false))
            .andExpect(jsonPath("$.data.errors[*].code", nnHasItem("SLA_REMINDER_INVALID")))
            .andExpect(jsonPath("$.data.errors[*].code", nnHasItem("FIELD_MIN_MAX_INVALID")))
            .andExpect(jsonPath("$.data.errors[*].code", nnHasItem("FIELD_OPTIONS_REQUIRED")))
            .andExpect(jsonPath("$.data.errors[*].code", nnHasItem("UNSAFE_CONDITION_EXPRESSION")))
            .andExpect(jsonPath("$.data.errors[*].code", nnHasItem("CONDITION_FIELD_UNKNOWN")))
            .andExpect(jsonPath("$.data.errors[*].code", nnHasItem("CONDITION_BRANCHES_REQUIRED")))
            .andExpect(jsonPath("$.data.errors[*].code", nnHasItem("APPROVAL_OUTGOING_REQUIRED")))
            .andExpect(jsonPath("$.data.errors[*].code", nnHasItem("ORPHANED_STEP")))
            .andExpect(jsonPath("$.data.errors[*].code", nnHasItem("CIRCULAR_LOOP_DETECTED")));

        // Publishing invalid workflow is blocked with 400 WORKFLOW_VALIDATION_FAILED
        mockMvc.perform(post("/api/v1/workflows/{id}/publish", brokenId)
                .header("Authorization", "Bearer " + acmeAdminToken))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.success").value(false))
            .andExpect(jsonPath("$.errorCode").value("WORKFLOW_VALIDATION_FAILED"))
            .andExpect(jsonPath("$.data.valid").value(false));

        // Now create and publish a valid conditional workflow
        WorkflowRequest validPurchase = buildPurchaseWorkflowRequest("Valid Purchase Flow", "PURCHASE_VALID");
        MvcResult createValid = mockMvc.perform(post("/api/v1/workflows")
                .header("Authorization", "Bearer " + acmeAdminToken)
                .contentType(jsonMediaType())
                .content(toJson(validPurchase)))
            .andExpect(status().isCreated())
            .andReturn();
        String validId = readDataField(createValid, "id");

        mockMvc.perform(post("/api/v1/workflows/{id}/publish", validId)
                .header("Authorization", "Bearer " + acmeAdminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("PUBLISHED"))
            .andExpect(jsonPath("$.data.publishedVersionNumber").value(1))
            .andExpect(jsonPath("$.data.activeVersion.status").value("PUBLISHED"))
            .andExpect(jsonPath("$.data.activeVersion.versionNumber").value(1));
    }

    @Test
    void versioningPreservesPublishedSnapshotAndAllowsDraftEditingAndDuplication() throws Exception {
        WorkflowRequest v1Request = buildSimpleApprovalRequest("Expense Claim", "EXPENSE_V", "Finance");
        MvcResult created = mockMvc.perform(post("/api/v1/workflows")
                .header("Authorization", "Bearer " + acmeAdminToken)
                .contentType(jsonMediaType())
                .content(toJson(v1Request)))
            .andExpect(status().isCreated())
            .andReturn();
        String workflowId = readDataField(created, "id");

        // Publish v1
        mockMvc.perform(post("/api/v1/workflows/{id}/publish", workflowId)
                .header("Authorization", "Bearer " + acmeAdminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.publishedVersionNumber").value(1));

        // Updating a PUBLISHED workflow creates v2 DRAFT and preserves v1 snapshot
        WorkflowRequest v2Edit = new WorkflowRequest(
            "Expense Claim Updated",
            "EXPENSE_V",
            "Added Finance final check in v2",
            "Finance",
            new SlaConfigDto(72, 12, true),
            v1Request.form(),
            List.of(
                startStep("start", 1),
                approvalRoleStep("mgr_app", "Department Manager", RoleName.MANAGER, 2),
                approvalRoleStep("fin_app", "Finance Approver", RoleName.APPROVER, 3),
                endStep("end", 4)
            ),
            List.of(
                nextTransition("start", "mgr_app", 1),
                nextTransition("mgr_app", "fin_app", 1),
                nextTransition("fin_app", "end", 1)
            )
        );

        mockMvc.perform(put("/api/v1/workflows/{id}", workflowId)
                .header("Authorization", "Bearer " + acmeAdminToken)
                .contentType(jsonMediaType())
                .content(toJson(v2Edit)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.currentVersionNumber").value(2))
            .andExpect(jsonPath("$.data.publishedVersionNumber").value(1))
            .andExpect(jsonPath("$.data.status").value("PUBLISHED"))
            .andExpect(jsonPath("$.data.activeVersion.versionNumber").value(2))
            .andExpect(jsonPath("$.data.activeVersion.status").value("DRAFT"))
            .andExpect(jsonPath("$.data.activeVersion.steps", nnHasSize(4)));

        // Version history shows v2 DRAFT and immutable v1 PUBLISHED
        mockMvc.perform(get("/api/v1/workflows/{id}/versions", workflowId)
                .header("Authorization", "Bearer " + acmeAdminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data", nnHasSize(2)))
            .andExpect(jsonPath("$.data[0].versionNumber").value(2))
            .andExpect(jsonPath("$.data[0].status").value("DRAFT"))
            .andExpect(jsonPath("$.data[1].versionNumber").value(1))
            .andExpect(jsonPath("$.data[1].status").value("PUBLISHED"))
            .andExpect(jsonPath("$.data[1].steps", nnHasSize(3)));

        // Publishing v2 marks v1 ARCHIVED and v2 PUBLISHED
        mockMvc.perform(post("/api/v1/workflows/{id}/publish", workflowId)
                .header("Authorization", "Bearer " + acmeAdminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.currentVersionNumber").value(2))
            .andExpect(jsonPath("$.data.publishedVersionNumber").value(2))
            .andExpect(jsonPath("$.data.status").value("PUBLISHED"));

        mockMvc.perform(get("/api/v1/workflows/{id}/versions", workflowId)
                .header("Authorization", "Bearer " + acmeAdminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].status").value("PUBLISHED"))
            .andExpect(jsonPath("$.data[1].status").value("ARCHIVED"));

        // Duplicate workflow creates a fresh DRAFT v1 copy
        mockMvc.perform(post("/api/v1/workflows/{id}/duplicate", workflowId)
                .header("Authorization", "Bearer " + acmeAdminToken))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.name").value(nnContains("Copy")))
            .andExpect(jsonPath("$.data.status").value("DRAFT"))
            .andExpect(jsonPath("$.data.currentVersionNumber").value(1));

        // Archiving blocks further edits until restored to DRAFT
        mockMvc.perform(patch("/api/v1/workflows/{id}/status", workflowId)
                .header("Authorization", "Bearer " + acmeAdminToken)
                .contentType(jsonMediaType())
                .content(toJson(new UpdateWorkflowStatusRequest(WorkflowStatus.ARCHIVED))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("ARCHIVED"));

        mockMvc.perform(put("/api/v1/workflows/{id}", workflowId)
                .header("Authorization", "Bearer " + acmeAdminToken)
                .contentType(jsonMediaType())
                .content(toJson(v2Edit)))
            .andExpect(status().isBadRequest());
    }

    @Test
    void templatesListAndInstantiateAsDraftAndRbacAndTenantIsolationHold() throws Exception {
        // Seeded templates available to authenticated users
        MvcResult templatesRes = mockMvc.perform(get("/api/v1/workflow-templates")
                .header("Authorization", "Bearer " + acmeRequesterToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data", nnHasMinSize(6)))
            .andExpect(jsonPath("$.data[*].code", nnHasItem("TPL_LEAVE_APPROVAL")))
            .andReturn();

        JsonNode templates = objectMapper.readTree(templatesRes.getResponse().getContentAsString()).path("data");
        String firstTemplateId = templates.get(0).path("id").asText();

        // Requester cannot create from template
        mockMvc.perform(post("/api/v1/workflows/from-template/{templateId}", firstTemplateId)
                .header("Authorization", "Bearer " + acmeRequesterToken))
            .andExpect(status().isForbidden());

        // Admin creates DRAFT workflow from template (never auto-published)
        MvcResult fromTplRes = mockMvc.perform(post("/api/v1/workflows/from-template/{templateId}", firstTemplateId)
                .header("Authorization", "Bearer " + acmeAdminToken))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.status").value("DRAFT"))
            .andExpect(jsonPath("$.data.publishedVersionNumber").doesNotExist())
            .andExpect(jsonPath("$.data.activeVersion.status").value("DRAFT"))
            .andReturn();

        String draftFromTplId = readDataField(fromTplRes, "id");

        // Manager can read DRAFT workflows & dashboard, cannot mutate/publish
        mockMvc.perform(get("/api/v1/workflows/{id}", draftFromTplId)
                .header("Authorization", "Bearer " + acmeManagerToken))
            .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/workflows/{id}/publish", draftFromTplId)
                .header("Authorization", "Bearer " + acmeManagerToken))
            .andExpect(status().isForbidden());

        // Requester cannot read DRAFT workflow or dashboard
        mockMvc.perform(get("/api/v1/workflows/{id}", draftFromTplId)
                .header("Authorization", "Bearer " + acmeRequesterToken))
            .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/workflows/dashboard")
                .header("Authorization", "Bearer " + acmeRequesterToken))
            .andExpect(status().isForbidden());

        // Publish workflow so Requester can list & view it
        mockMvc.perform(post("/api/v1/workflows/{id}/publish", draftFromTplId)
                .header("Authorization", "Bearer " + acmeAdminToken))
            .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/workflows")
                .header("Authorization", "Bearer " + acmeRequesterToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.totalElements").value(1))
            .andExpect(jsonPath("$.data.items[0].status").value("PUBLISHED"));

        mockMvc.perform(get("/api/v1/workflows/{id}", draftFromTplId)
                .header("Authorization", "Bearer " + acmeRequesterToken))
            .andExpect(status().isOk());

        // Cross-tenant admin cannot view, edit, validate, publish, or delete Acme's workflow
        mockMvc.perform(get("/api/v1/workflows/{id}", draftFromTplId)
                .header("Authorization", "Bearer " + betaAdminToken))
            .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/v1/workflows/{id}/publish", draftFromTplId)
                .header("Authorization", "Bearer " + betaAdminToken))
            .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/v1/workflows/{id}", draftFromTplId)
                .header("Authorization", "Bearer " + betaAdminToken))
            .andExpect(status().isNotFound());

        // Unauthenticated request rejected with 401
        mockMvc.perform(get("/api/v1/workflows"))
            .andExpect(status().isUnauthorized());
    }

    private WorkflowRequest buildPurchaseWorkflowRequest(String name, String code) {
        return new WorkflowRequest(
            name,
            code,
            "Conditional purchase routing based on amount",
            "Procurement",
            new SlaConfigDto(48, 8, true),
            new FormDefinitionDto(
                null,
                "Purchase Request Form",
                "Provide item details and estimated cost",
                List.of(
                    new FormFieldDto(null, "item_name", "Item Name", FormFieldType.TEXT, null, "MacBook Pro", null, true, List.of(), null, 1),
                    new FormFieldDto(null, "amount", "Estimated Cost", FormFieldType.NUMBER, null, "15000", null, true, List.of(),
                        new FieldValidationDto(1.0, 1000000.0, null, null, null, null), 2),
                    new FormFieldDto(null, "vendor_tier", "Vendor Tier", FormFieldType.SELECT, null, null, "Approved", false, List.of("Approved", "New"), null, 3)
                )
            ),
            List.of(
                startStep("start", 1),
                conditionStep("amount_gate", "Cost Threshold Check", 2),
                approvalRoleStep("finance_app", "Finance Approval", RoleName.APPROVER, 3),
                approvalDeptMgrStep("mgr_app", "Manager Approval", 4),
                endStep("end", 5)
            ),
            List.of(
                nextTransition("start", "amount_gate", 1),
                new WorkflowTransitionDto(
                    null, "amount_gate", "finance_app", "Over 10,000", TransitionRouteType.CONDITION_TRUE,
                    new ConditionGroupDto(ConditionLogic.AND, List.of(
                        new ConditionRuleDto("amount", ConditionFieldType.NUMBER, ConditionOperator.GREATER_THAN, "10000")
                    )),
                    1
                ),
                new WorkflowTransitionDto(null, "amount_gate", "mgr_app", "Else <= 10,000", TransitionRouteType.CONDITION_FALSE, null, 2),
                nextTransition("finance_app", "end", 1),
                nextTransition("mgr_app", "end", 1)
            )
        );
    }

    private WorkflowRequest buildSimpleApprovalRequest(String name, String code, String category) {
        return new WorkflowRequest(
            name,
            code,
            "Simple single-approver workflow",
            category,
            new SlaConfigDto(24, 4, false),
            new FormDefinitionDto(
                null,
                "Standard Request",
                null,
                List.of(
                    new FormFieldDto(null, "summary", "Summary", FormFieldType.TEXT, null, "Reason", null, true, List.of(), null, 1)
                )
            ),
            List.of(
                startStep("start", 1),
                approvalDeptMgrStep("mgr_app", "Manager Approval", 2),
                endStep("end", 3)
            ),
            List.of(
                nextTransition("start", "mgr_app", 1),
                nextTransition("mgr_app", "end", 1)
            )
        );
    }

    private WorkflowStepDto startStep(String key, int order) {
        return new WorkflowStepDto(null, key, "Request Submitted", "Starts flow", StepType.START, order,
            null, null, null, null, null, null, true, true, Map.of(), 0, order * 120);
    }

    private WorkflowStepDto endStep(String key, int order) {
        return new WorkflowStepDto(null, key, "Request Completed", "Ends flow", StepType.END, order,
            null, null, null, null, null, null, true, true, Map.of(), 0, order * 120);
    }

    private WorkflowStepDto conditionStep(String key, String name, int order) {
        return new WorkflowStepDto(null, key, name, "Evaluate structured rules", StepType.CONDITION, order,
            null, null, null, null, null, null, true, true, Map.of(), 0, order * 120);
    }

    private WorkflowStepDto approvalRoleStep(String key, String name, RoleName role, int order) {
        return new WorkflowStepDto(null, key, name, "Role-based approval", StepType.APPROVAL, order,
            AssigneeType.ROLE, role, null, null, ApprovalPolicy.ANY_ONE, 24, true, true, Map.of(), 0, order * 120);
    }

    private WorkflowStepDto approvalDeptMgrStep(String key, String name, int order) {
        return new WorkflowStepDto(null, key, name, "Department manager approval", StepType.APPROVAL, order,
            AssigneeType.DEPARTMENT_MANAGER, null, null, null, ApprovalPolicy.ANY_ONE, 24, true, true, Map.of(), 0, order * 120);
    }

    private WorkflowTransitionDto nextTransition(String from, String to, int priority) {
        return new WorkflowTransitionDto(null, from, to, null, TransitionRouteType.NEXT, null, priority);
    }

    private Organization createOrganization(String name, String slug) {
        Organization org = new Organization();
        org.setName(name);
        org.setSlug(slug);
        org.setStatus(OrganizationStatus.ACTIVE);
        return organizationRepository.save(org);
    }

    private User createUser(Organization org, String fullName, String email, RoleName roleName) {
        Role role = roleRepository.findByName(roleName)
            .orElseThrow(() -> new IllegalStateException("Missing seeded role: " + roleName));
        User user = new User();
        user.setOrganization(org);
        user.setFullName(fullName);
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(TEST_PASSWORD));
        user.setActive(true);
        user.setRoles(Set.of(role));
        return userRepository.save(user);
    }

    private String login(String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                .contentType(jsonMediaType())
                .content(toJson(Map.of("email", email, "password", TEST_PASSWORD))))
            .andExpect(status().isOk())
            .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
            .path("data")
            .path("accessToken")
            .asText();
    }

    private String readDataField(MvcResult result, String field) throws Exception {
        UUID id = UUID.fromString(
            objectMapper.readTree(result.getResponse().getContentAsString())
                .path("data")
                .path(field)
                .asText()
        );
        return NullSafe.uuid(id).toString();
    }

    @SuppressWarnings("null")
    private static @NonNull Matcher<Collection<?>> nnHasSize(int size) {
        return Objects.requireNonNull(hasSize(size));
    }

    @SuppressWarnings("null")
    private static @NonNull Matcher<Collection<?>> nnHasMinSize(int minSize) {
        return Objects.requireNonNull(hasSize(greaterThanOrEqualTo(minSize)));
    }

    @SuppressWarnings("null")
    private static @NonNull Matcher<Iterable<? super String>> nnHasItem(String item) {
        return Objects.requireNonNull(hasItem(item));
    }

    @SuppressWarnings("null")
    private static @NonNull Matcher<String> nnContains(String substring) {
        return Objects.requireNonNull(containsString(substring));
    }

    @SuppressWarnings("null")
    private static @NonNull MediaType jsonMediaType() {
        return MediaType.APPLICATION_JSON;
    }

    @SuppressWarnings("null")
    private @NonNull String toJson(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }
}
