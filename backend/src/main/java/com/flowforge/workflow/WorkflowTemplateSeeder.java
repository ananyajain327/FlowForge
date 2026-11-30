package com.flowforge.workflow;

import com.flowforge.user.RoleName;
import com.flowforge.workflow.dto.ConditionGroupDto;
import com.flowforge.workflow.dto.ConditionRuleDto;
import com.flowforge.workflow.dto.FieldValidationDto;
import com.flowforge.workflow.dto.FormDefinitionDto;
import com.flowforge.workflow.dto.FormFieldDto;
import com.flowforge.workflow.dto.SlaConfigDto;
import com.flowforge.workflow.dto.WorkflowRequest;
import com.flowforge.workflow.dto.WorkflowStepDto;
import com.flowforge.workflow.dto.WorkflowTransitionDto;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class WorkflowTemplateSeeder implements ApplicationRunner {

    private final WorkflowTemplateRepository templateRepository;
    private final WorkflowJsonMapper jsonMapper;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        seedTemplate("TPL_LEAVE_APPROVAL", buildLeaveApproval());
        seedTemplate("TPL_PURCHASE_APPROVAL", buildPurchaseApproval());
        seedTemplate("TPL_EXPENSE_REIMBURSEMENT", buildExpenseReimbursement());
        seedTemplate("TPL_EMPLOYEE_ONBOARDING", buildEmployeeOnboarding());
        seedTemplate("TPL_DOCUMENT_APPROVAL", buildDocumentApproval());
        seedTemplate("TPL_IT_SUPPORT", buildItSupport());
    }

    private void seedTemplate(String code, WorkflowRequest def) {
        if (templateRepository.findByCodeIgnoreCase(code).isPresent()) {
            return;
        }
        WorkflowTemplate tpl = new WorkflowTemplate();
        tpl.setCode(code);
        tpl.setName(def.name());
        tpl.setDescription(def.description() != null ? def.description() : def.name());
        tpl.setCategory(def.category());
        tpl.setStepCount(def.steps() != null ? def.steps().size() : 0);
        tpl.setDefinitionJson(jsonMapper.writeJson(def));
        tpl.setActive(true);
        templateRepository.save(tpl);
        log.info("Seeded workflow template code={}", code);
    }

    private static WorkflowStepDto startStep(String desc) {
        return new WorkflowStepDto(
            null, "start", "Request Submitted", desc,
            StepType.START, 0, null, null, null, null, null, null, true, false, null, 0, 0
        );
    }

    private static WorkflowStepDto endStep(int order, String desc) {
        return new WorkflowStepDto(
            null, "end", "Request Completed", desc,
            StepType.END, order, null, null, null, null, null, null, true, false, null, 0, order * 120
        );
    }

    private static WorkflowStepDto approvalRoleStep(
        String key, String name, String desc, int order, RoleName role, int deadlineHours
    ) {
        return new WorkflowStepDto(
            null, key, name, desc, StepType.APPROVAL, order,
            AssigneeType.ROLE, role, null, null, ApprovalPolicy.ANY_ONE,
            deadlineHours, true, true, null, 0, order * 120
        );
    }

    private static WorkflowStepDto approvalDeptManagerStep(String key, String name, String desc, int order, int deadlineHours) {
        return new WorkflowStepDto(
            null, key, name, desc, StepType.APPROVAL, order,
            AssigneeType.DEPARTMENT_MANAGER, null, null, null, ApprovalPolicy.ANY_ONE,
            deadlineHours, true, true, null, 0, order * 120
        );
    }

    private static WorkflowStepDto conditionStep(String key, String name, String desc, int order) {
        return new WorkflowStepDto(
            null, key, name, desc, StepType.CONDITION, order,
            null, null, null, null, null, null, true, false, null, 0, order * 120
        );
    }

    private static WorkflowRequest buildLeaveApproval() {
        List<FormFieldDto> fields = List.of(
            new FormFieldDto(null, "employee_name", "Employee Name", FormFieldType.TEXT, null, "Full name", null, true, null, null, 0),
            new FormFieldDto(null, "department", "Department", FormFieldType.TEXT, null, "e.g. Engineering", null, true, null, null, 1),
            new FormFieldDto(null, "leave_type", "Leave Type", FormFieldType.SELECT, null, null, "Annual", true, List.of("Annual", "Sick", "Casual", "Emergency"), null, 2),
            new FormFieldDto(null, "leave_days", "Total Leave Days", FormFieldType.NUMBER, null, "Number of days", "1", true, null, new FieldValidationDto(1.0, 90.0, null, null, null, null), 3),
            new FormFieldDto(null, "start_date", "Start Date", FormFieldType.DATE, null, null, null, true, null, null, 4),
            new FormFieldDto(null, "end_date", "End Date", FormFieldType.DATE, null, null, null, true, null, null, 5),
            new FormFieldDto(null, "reason", "Reason", FormFieldType.TEXTAREA, null, "Provide brief context", null, true, null, null, 6),
            new FormFieldDto(null, "supporting_doc", "Supporting Document", FormFieldType.FILE, "Optional medical or travel attachment", null, null, false, null, null, 7)
        );
        List<WorkflowStepDto> steps = List.of(
            startStep("Employee submits leave request form"),
            approvalDeptManagerStep("mgr_approval", "Department Manager Approval", "Initial leave coverage review", 1, 24),
            conditionStep("duration_check", "Check Leave Duration", "Escalate leaves exceeding 3 days to HOD", 2),
            approvalRoleStep("hod_approval", "HOD / Senior Approval", "Extended leave sign-off", 3, RoleName.ADMIN, 24),
            endStep(4, "Leave decision finalized")
        );
        List<WorkflowTransitionDto> transitions = List.of(
            new WorkflowTransitionDto(null, "start", "mgr_approval", "Submit", TransitionRouteType.NEXT, null, 0),
            new WorkflowTransitionDto(null, "mgr_approval", "duration_check", "Approved", TransitionRouteType.NEXT, null, 1),
            new WorkflowTransitionDto(
                null, "duration_check", "hod_approval", "Days > 3", TransitionRouteType.CONDITION_TRUE,
                new ConditionGroupDto(ConditionLogic.AND, List.of(
                    new ConditionRuleDto("leave_days", ConditionFieldType.NUMBER, ConditionOperator.GREATER_THAN, "3")
                )), 2
            ),
            new WorkflowTransitionDto(null, "duration_check", "end", "Days <= 3", TransitionRouteType.CONDITION_FALSE, null, 3),
            new WorkflowTransitionDto(null, "hod_approval", "end", "Finalized", TransitionRouteType.NEXT, null, 4)
        );
        return new WorkflowRequest(
            "Leave Approval", null,
            "Multi-level leave approval routing through Department Manager and HOD for extended durations.",
            "HR", new SlaConfigDto(48, 12, true),
            new FormDefinitionDto(null, "Leave Request Form", "Submit leave dates and supporting justification", fields),
            steps, transitions
        );
    }

    private static WorkflowRequest buildPurchaseApproval() {
        List<FormFieldDto> fields = List.of(
            new FormFieldDto(null, "item_name", "Item Name", FormFieldType.TEXT, null, "e.g. Lab Workstation", null, true, null, null, 0),
            new FormFieldDto(null, "quantity", "Quantity", FormFieldType.NUMBER, null, "1", "1", true, null, new FieldValidationDto(1.0, 1000.0, null, null, null, null), 1),
            new FormFieldDto(null, "estimated_cost", "Estimated Cost (INR)", FormFieldType.NUMBER, null, "Total amount in INR", null, true, null, new FieldValidationDto(1.0, null, null, null, null, null), 2),
            new FormFieldDto(null, "vendor", "Vendor", FormFieldType.TEXT, null, "Preferred supplier name", null, true, null, null, 3),
            new FormFieldDto(null, "justification", "Justification", FormFieldType.TEXTAREA, null, "Business need for this purchase", null, true, null, null, 4)
        );
        List<WorkflowStepDto> steps = List.of(
            startStep("Requester submits purchase requisition"),
            approvalDeptManagerStep("mgr_approval", "Manager Approval", "Department budget check", 1, 24),
            conditionStep("amount_tier_1", "Amount > 10,000?", "Route purchases above 10,000 to Finance", 2),
            approvalRoleStep("finance_approval", "Finance Approval", "Finance compliance verification", 3, RoleName.APPROVER, 36),
            conditionStep("amount_tier_2", "Amount > 50,000?", "Route high-value purchases above 50,000 to Director", 4),
            approvalRoleStep("director_approval", "Director Approval", "Executive budget sign-off", 5, RoleName.ADMIN, 48),
            endStep(6, "Purchase approved and ready for procurement")
        );
        List<WorkflowTransitionDto> transitions = List.of(
            new WorkflowTransitionDto(null, "start", "mgr_approval", "Submit", TransitionRouteType.NEXT, null, 0),
            new WorkflowTransitionDto(null, "mgr_approval", "amount_tier_1", "Approved", TransitionRouteType.NEXT, null, 1),
            new WorkflowTransitionDto(
                null, "amount_tier_1", "finance_approval", "Cost > 10,000", TransitionRouteType.CONDITION_TRUE,
                new ConditionGroupDto(ConditionLogic.AND, List.of(
                    new ConditionRuleDto("estimated_cost", ConditionFieldType.NUMBER, ConditionOperator.GREATER_THAN, "10000")
                )), 2
            ),
            new WorkflowTransitionDto(null, "amount_tier_1", "end", "Cost <= 10,000", TransitionRouteType.CONDITION_FALSE, null, 3),
            new WorkflowTransitionDto(null, "finance_approval", "amount_tier_2", "Verified", TransitionRouteType.NEXT, null, 4),
            new WorkflowTransitionDto(
                null, "amount_tier_2", "director_approval", "Cost > 50,000", TransitionRouteType.CONDITION_TRUE,
                new ConditionGroupDto(ConditionLogic.AND, List.of(
                    new ConditionRuleDto("estimated_cost", ConditionFieldType.NUMBER, ConditionOperator.GREATER_THAN, "50000")
                )), 5
            ),
            new WorkflowTransitionDto(null, "amount_tier_2", "end", "Cost <= 50,000", TransitionRouteType.CONDITION_FALSE, null, 6),
            new WorkflowTransitionDto(null, "director_approval", "end", "Signed Off", TransitionRouteType.NEXT, null, 7)
        );
        return new WorkflowRequest(
            "Purchase Approval", null,
            "Tiered procurement approval based on estimated cost thresholds (10k Finance, 50k Director).",
            "Procurement", new SlaConfigDto(72, 16, true),
            new FormDefinitionDto(null, "Purchase Requisition Form", "Provide item specification, vendor, and cost estimate", fields),
            steps, transitions
        );
    }

    private static WorkflowRequest buildExpenseReimbursement() {
        List<FormFieldDto> fields = List.of(
            new FormFieldDto(null, "expense_title", "Expense Title", FormFieldType.TEXT, null, "e.g. Conference Travel", null, true, null, null, 0),
            new FormFieldDto(null, "expense_category", "Category", FormFieldType.SELECT, null, null, "Travel", true, List.of("Travel", "Meals", "Software", "Supplies"), null, 1),
            new FormFieldDto(null, "amount", "Amount", FormFieldType.NUMBER, null, "Claim amount", null, true, null, new FieldValidationDto(1.0, null, null, null, null, null), 2),
            new FormFieldDto(null, "expense_date", "Expense Date", FormFieldType.DATE, null, null, null, true, null, null, 3),
            new FormFieldDto(null, "receipt", "Receipt Attachment", FormFieldType.FILE, "Upload invoice or receipt", null, null, true, null, null, 4),
            new FormFieldDto(null, "notes", "Notes", FormFieldType.TEXTAREA, null, "Additional context", null, false, null, null, 5)
        );
        List<WorkflowStepDto> steps = List.of(
            startStep("Claimant submits expense reimbursement"),
            approvalDeptManagerStep("mgr_review", "Manager Verification", "Verify business expense validity", 1, 24),
            conditionStep("claim_threshold", "Amount > 5,000?", "Route larger claims to Finance audit", 2),
            approvalRoleStep("finance_review", "Finance Audit", "Verify receipts and payout", 3, RoleName.APPROVER, 36),
            endStep(4, "Reimbursement processed")
        );
        List<WorkflowTransitionDto> transitions = List.of(
            new WorkflowTransitionDto(null, "start", "mgr_review", "Submit", TransitionRouteType.NEXT, null, 0),
            new WorkflowTransitionDto(null, "mgr_review", "claim_threshold", "Verified", TransitionRouteType.NEXT, null, 1),
            new WorkflowTransitionDto(
                null, "claim_threshold", "finance_review", "Amount > 5,000", TransitionRouteType.CONDITION_TRUE,
                new ConditionGroupDto(ConditionLogic.AND, List.of(
                    new ConditionRuleDto("amount", ConditionFieldType.NUMBER, ConditionOperator.GREATER_THAN, "5000")
                )), 2
            ),
            new WorkflowTransitionDto(null, "claim_threshold", "end", "Amount <= 5,000", TransitionRouteType.CONDITION_FALSE, null, 3),
            new WorkflowTransitionDto(null, "finance_review", "end", "Approved", TransitionRouteType.NEXT, null, 4)
        );
        return new WorkflowRequest(
            "Expense Reimbursement", null,
            "Streamlined expense claim verification with automatic Finance audit above 5,000.",
            "Finance", new SlaConfigDto(48, 12, true),
            new FormDefinitionDto(null, "Expense Reimbursement Form", "Attach itemized expense details and receipt", fields),
            steps, transitions
        );
    }

    private static WorkflowRequest buildEmployeeOnboarding() {
        List<FormFieldDto> fields = List.of(
            new FormFieldDto(null, "candidate_name", "New Hire Name", FormFieldType.TEXT, null, "Full legal name", null, true, null, null, 0),
            new FormFieldDto(null, "work_email", "Work Email", FormFieldType.EMAIL, null, "hire@organization.edu", null, true, null, null, 1),
            new FormFieldDto(null, "joining_date", "Joining Date", FormFieldType.DATE, null, null, null, true, null, null, 2),
            new FormFieldDto(null, "equipment_package", "Equipment Package", FormFieldType.RADIO, null, null, "Standard Laptop", true, List.of("Standard Laptop", "Engineering Workstation", "Remote Kit"), null, 3),
            new FormFieldDto(null, "remote_access", "VPN & Cloud Access Needed", FormFieldType.CHECKBOX, null, null, "true", false, null, null, 4)
        );
        List<WorkflowStepDto> steps = List.of(
            startStep("HR initiates new hire onboarding"),
            approvalRoleStep("hr_docs", "HR Document Sign-off", "Confirm signed offer and compliance forms", 1, RoleName.MANAGER, 24),
            approvalRoleStep("it_provisioning", "IT Equipment & Account Setup", "Provision laptop and workspace credentials", 2, RoleName.APPROVER, 48),
            endStep(3, "Onboarding checklist completed")
        );
        List<WorkflowTransitionDto> transitions = List.of(
            new WorkflowTransitionDto(null, "start", "hr_docs", "Start", TransitionRouteType.NEXT, null, 0),
            new WorkflowTransitionDto(null, "hr_docs", "it_provisioning", "Docs Verified", TransitionRouteType.NEXT, null, 1),
            new WorkflowTransitionDto(null, "it_provisioning", "end", "Provisioned", TransitionRouteType.NEXT, null, 2)
        );
        return new WorkflowRequest(
            "Employee Onboarding", null,
            "Standardized HR document verification followed by IT equipment and account provisioning.",
            "HR", new SlaConfigDto(72, 24, true),
            new FormDefinitionDto(null, "Employee Onboarding Request", "New hire details and provisioning checklist", fields),
            steps, transitions
        );
    }

    private static WorkflowRequest buildDocumentApproval() {
        List<FormFieldDto> fields = List.of(
            new FormFieldDto(null, "doc_title", "Document Title", FormFieldType.TEXT, null, "Policy or contract name", null, true, null, null, 0),
            new FormFieldDto(null, "doc_type", "Document Type", FormFieldType.SELECT, null, null, "Policy", true, List.of("Policy", "Contract", "SOP", "Proposal"), null, 1),
            new FormFieldDto(null, "confidentiality", "Confidentiality Level", FormFieldType.SELECT, null, null, "Internal", true, List.of("Public", "Internal", "Confidential"), null, 2),
            new FormFieldDto(null, "summary", "Executive Summary", FormFieldType.TEXTAREA, null, "Key changes or purpose", null, true, null, null, 3),
            new FormFieldDto(null, "document_file", "Document File", FormFieldType.FILE, "Upload PDF or DOCX draft", null, null, true, null, null, 4)
        );
        List<WorkflowStepDto> steps = List.of(
            startStep("Author submits document for review"),
            approvalDeptManagerStep("dept_review", "Department Head Review", "Review content accuracy", 1, 24),
            conditionStep("confidentiality_check", "Confidential Document?", "Require Admin sign-off for confidential files", 2),
            approvalRoleStep("exec_signoff", "Executive Sign-off", "Final executive approval", 3, RoleName.ADMIN, 48),
            endStep(4, "Document approved and ready for distribution")
        );
        List<WorkflowTransitionDto> transitions = List.of(
            new WorkflowTransitionDto(null, "start", "dept_review", "Submit", TransitionRouteType.NEXT, null, 0),
            new WorkflowTransitionDto(null, "dept_review", "confidentiality_check", "Reviewed", TransitionRouteType.NEXT, null, 1),
            new WorkflowTransitionDto(
                null, "confidentiality_check", "exec_signoff", "Confidential", TransitionRouteType.CONDITION_TRUE,
                new ConditionGroupDto(ConditionLogic.AND, List.of(
                    new ConditionRuleDto("confidentiality", ConditionFieldType.DROPDOWN, ConditionOperator.EQUALS, "Confidential")
                )), 2
            ),
            new WorkflowTransitionDto(null, "confidentiality_check", "end", "Standard", TransitionRouteType.CONDITION_FALSE, null, 3),
            new WorkflowTransitionDto(null, "exec_signoff", "end", "Signed Off", TransitionRouteType.NEXT, null, 4)
        );
        return new WorkflowRequest(
            "Document Approval", null,
            "Controlled document review with automatic executive sign-off for Confidential documents.",
            "Operations", new SlaConfigDto(48, 12, true),
            new FormDefinitionDto(null, "Document Sign-off Form", "Provide metadata and upload document for review", fields),
            steps, transitions
        );
    }

    private static WorkflowRequest buildItSupport() {
        List<FormFieldDto> fields = List.of(
            new FormFieldDto(null, "ticket_subject", "Subject", FormFieldType.TEXT, null, "Brief summary of IT request", null, true, null, null, 0),
            new FormFieldDto(null, "issue_category", "Category", FormFieldType.SELECT, null, null, "Access", true, List.of("Access", "Hardware", "Software", "Network"), null, 1),
            new FormFieldDto(null, "urgency", "Urgency", FormFieldType.SELECT, null, null, "Medium", true, List.of("Low", "Medium", "High", "Critical"), null, 2),
            new FormFieldDto(null, "details", "Details", FormFieldType.TEXTAREA, null, "Describe affected systems or access needed", null, true, null, null, 3)
        );
        List<WorkflowStepDto> steps = List.of(
            startStep("User opens IT support ticket"),
            conditionStep("urgency_route", "Critical Priority?", "Escalate Critical tickets straight to IT Manager", 1),
            approvalRoleStep("it_manager", "IT Manager Fast-Track", "Immediate critical incident triage", 2, RoleName.MANAGER, 4),
            approvalRoleStep("it_queue", "IT Approver Review", "Standard IT request fulfillment", 3, RoleName.APPROVER, 24),
            endStep(4, "IT request resolved")
        );
        List<WorkflowTransitionDto> transitions = List.of(
            new WorkflowTransitionDto(null, "start", "urgency_route", "Triage", TransitionRouteType.NEXT, null, 0),
            new WorkflowTransitionDto(
                null, "urgency_route", "it_manager", "Critical", TransitionRouteType.CONDITION_TRUE,
                new ConditionGroupDto(ConditionLogic.AND, List.of(
                    new ConditionRuleDto("urgency", ConditionFieldType.DROPDOWN, ConditionOperator.EQUALS, "Critical")
                )), 1
            ),
            new WorkflowTransitionDto(null, "urgency_route", "it_queue", "Standard", TransitionRouteType.CONDITION_FALSE, null, 2),
            new WorkflowTransitionDto(null, "it_manager", "end", "Resolved", TransitionRouteType.NEXT, null, 3),
            new WorkflowTransitionDto(null, "it_queue", "end", "Resolved", TransitionRouteType.NEXT, null, 4)
        );
        return new WorkflowRequest(
            "IT Support Request", null,
            "Priority-based IT ticket routing that fast-tracks Critical requests to IT Managers.",
            "IT Operations", new SlaConfigDto(24, 4, true),
            new FormDefinitionDto(null, "IT Support Ticket Form", "Submit access, software, or hardware support requests", fields),
            steps, transitions
        );
    }
}
