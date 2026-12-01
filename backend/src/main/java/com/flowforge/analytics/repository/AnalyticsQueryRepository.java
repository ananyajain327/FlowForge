package com.flowforge.analytics.repository;

import com.flowforge.analytics.dto.AnalyticsFilter;
import com.flowforge.analytics.service.AnalyticsScope;
import com.flowforge.approval.ApprovalDecision;
import com.flowforge.approval.entity.ApprovalRecord;
import com.flowforge.request.RequestStatus;
import com.flowforge.request.entity.ServiceRequest;
import com.flowforge.sla.SlaStatus;
import com.flowforge.sla.entity.EscalationRecord;
import com.flowforge.sla.entity.SlaTrackingRecord;
import com.flowforge.task.TaskStatus;
import com.flowforge.task.entity.WorkflowTask;
import com.flowforge.user.User;
import com.flowforge.workflow.Workflow;
import com.flowforge.workflow.WorkflowStatus;
import com.flowforge.workflowengine.InstanceStatus;
import com.flowforge.workflowengine.entity.WorkflowInstance;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Tuple;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Parameterized Criteria API aggregation repository for Phase 11 Analytics.
 * Avoids loading full entity graphs into memory and enforces tenant + RBAC scope.
 */
@Repository
public class AnalyticsQueryRepository {

    @PersistenceContext
    private EntityManager em;

    // -------------------------------------------------------------------------
    // Requests
    // -------------------------------------------------------------------------

    public long countRequests(AnalyticsScope scope, AnalyticsFilter filter, Instant start, Instant end) {
        CriteriaBuilder cb = em.getCriteriaBuilder();
        CriteriaQuery<Long> cq = cb.createQuery(Long.class);
        Root<ServiceRequest> r = cq.from(ServiceRequest.class);
        cq.select(cb.count(r));
        List<Predicate> p = requestPredicates(cb, r, scope, filter, start, end);
        cq.where(p.toArray(new Predicate[0]));
        return em.createQuery(cq).getSingleResult();
    }

    public List<Tuple> countRequestsGroupedByStatus(AnalyticsScope scope, AnalyticsFilter filter) {
        CriteriaBuilder cb = em.getCriteriaBuilder();
        CriteriaQuery<Tuple> cq = cb.createTupleQuery();
        Root<ServiceRequest> r = cq.from(ServiceRequest.class);
        cq.multiselect(r.get("status").alias("status"), cb.count(r).alias("cnt"));
        List<Predicate> p = requestPredicates(cb, r, scope, filter, filter.startDate(), filter.endDate());
        cq.where(p.toArray(new Predicate[0]));
        cq.groupBy(r.get("status"));
        return em.createQuery(cq).getResultList();
    }

    public List<Tuple> fetchRequestTrendPoints(AnalyticsScope scope, AnalyticsFilter filter) {
        CriteriaBuilder cb = em.getCriteriaBuilder();
        CriteriaQuery<Tuple> cq = cb.createTupleQuery();
        Root<ServiceRequest> r = cq.from(ServiceRequest.class);
        cq.multiselect(
            r.get("status").alias("status"),
            r.get("createdAt").alias("createdAt"),
            r.get("submittedAt").alias("submittedAt"),
            r.get("completedAt").alias("completedAt")
        );
        List<Predicate> p = requestPredicates(cb, r, scope, filter, filter.startDate(), filter.endDate());
        cq.where(p.toArray(new Predicate[0]));
        return em.createQuery(cq).getResultList();
    }

    public List<Tuple> fetchRequestDurationPairs(AnalyticsScope scope, AnalyticsFilter filter, Instant start, Instant end) {
        CriteriaBuilder cb = em.getCriteriaBuilder();
        CriteriaQuery<Tuple> cq = cb.createTupleQuery();
        Root<ServiceRequest> r = cq.from(ServiceRequest.class);
        cq.multiselect(r.get("submittedAt").alias("startTs"), r.get("completedAt").alias("endTs"));
        List<Predicate> p = requestPredicates(cb, r, scope, filter, start, end);
        p.add(cb.isNotNull(r.get("submittedAt")));
        p.add(cb.isNotNull(r.get("completedAt")));
        cq.where(p.toArray(new Predicate[0]));
        return em.createQuery(cq).getResultList();
    }

    public List<Tuple> fetchDepartmentRequestStats(AnalyticsScope scope, AnalyticsFilter filter) {
        CriteriaBuilder cb = em.getCriteriaBuilder();
        CriteriaQuery<Tuple> cq = cb.createTupleQuery();
        Root<ServiceRequest> r = cq.from(ServiceRequest.class);
        var dept = r.join("department", JoinType.LEFT);
        cq.multiselect(
            dept.get("id").alias("deptId"),
            dept.get("name").alias("deptName"),
            r.get("status").alias("status"),
            r.get("submittedAt").alias("submittedAt"),
            r.get("completedAt").alias("completedAt")
        );
        List<Predicate> p = requestPredicates(cb, r, scope, filter, filter.startDate(), filter.endDate());
        cq.where(p.toArray(new Predicate[0]));
        return em.createQuery(cq).getResultList();
    }

    // -------------------------------------------------------------------------
    // Approvals
    // -------------------------------------------------------------------------

    public List<Tuple> fetchApprovalRecordsSummary(AnalyticsScope scope, AnalyticsFilter filter, Instant start, Instant end) {
        CriteriaBuilder cb = em.getCriteriaBuilder();
        CriteriaQuery<Tuple> cq = cb.createTupleQuery();
        Root<ApprovalRecord> a = cq.from(ApprovalRecord.class);
        var wf = a.join("workflowInstance", JoinType.INNER).join("workflow", JoinType.INNER);
        var step = a.join("workflowStep", JoinType.INNER);
        var task = a.join("task", JoinType.INNER);
        var req = a.join("request", JoinType.LEFT);
        var dept = req.join("department", JoinType.LEFT);

        cq.multiselect(
            a.get("decision").alias("decision"),
            a.get("decidedAt").alias("decidedAt"),
            task.get("assignedAt").alias("assignedAt"),
            wf.get("id").alias("wfId"),
            wf.get("name").alias("wfName"),
            step.get("id").alias("stepId"),
            step.get("name").alias("stepName"),
            dept.get("id").alias("deptId"),
            dept.get("name").alias("deptName")
        );
        List<Predicate> p = approvalPredicates(cb, a, req, dept, wf, task, scope, filter, start, end);
        cq.where(p.toArray(new Predicate[0]));
        return em.createQuery(cq).getResultList();
    }

    // -------------------------------------------------------------------------
    // Tasks & Workload
    // -------------------------------------------------------------------------

    public List<Tuple> fetchTaskSummaryRows(AnalyticsScope scope, AnalyticsFilter filter) {
        CriteriaBuilder cb = em.getCriteriaBuilder();
        CriteriaQuery<Tuple> cq = cb.createTupleQuery();
        Root<WorkflowTask> t = cq.from(WorkflowTask.class);
        var user = t.join("assignedUser", JoinType.LEFT);
        var role = t.join("assignedRole", JoinType.LEFT);
        var dept = t.join("assignedDepartment", JoinType.LEFT);
        var step = t.join("workflowStep", JoinType.INNER);
        var wf = t.join("workflowInstance", JoinType.INNER).join("workflow", JoinType.INNER);

        cq.multiselect(
            t.get("id").alias("taskId"),
            t.get("status").alias("status"),
            t.get("assignedAt").alias("assignedAt"),
            t.get("completedAt").alias("completedAt"),
            t.get("createdAt").alias("createdAt"),
            t.get("dueAt").alias("dueAt"),
            user.get("id").alias("userId"),
            user.get("fullName").alias("userName"),
            role.get("id").alias("roleId"),
            dept.get("id").alias("deptId"),
            dept.get("name").alias("deptName"),
            step.get("id").alias("stepId"),
            step.get("name").alias("stepName"),
            wf.get("id").alias("wfId"),
            wf.get("name").alias("wfName")
        );
        List<Predicate> p = taskPredicates(cb, t, dept, wf, scope, filter);
        cq.where(p.toArray(new Predicate[0]));
        return em.createQuery(cq).getResultList();
    }

    // -------------------------------------------------------------------------
    // Workflows
    // -------------------------------------------------------------------------

    public long countActiveWorkflows(UUID orgId) {
        CriteriaBuilder cb = em.getCriteriaBuilder();
        CriteriaQuery<Long> cq = cb.createQuery(Long.class);
        Root<Workflow> w = cq.from(Workflow.class);
        cq.select(cb.count(w));
        cq.where(
            cb.equal(w.get("organization").get("id"), orgId),
            cb.equal(w.get("status"), WorkflowStatus.PUBLISHED)
        );
        return em.createQuery(cq).getSingleResult();
    }

    public long countActiveUsers(UUID orgId) {
        CriteriaBuilder cb = em.getCriteriaBuilder();
        CriteriaQuery<Long> cq = cb.createQuery(Long.class);
        Root<User> u = cq.from(User.class);
        cq.select(cb.count(u));
        cq.where(
            cb.equal(u.get("organization").get("id"), orgId),
            cb.isTrue(u.get("active"))
        );
        return em.createQuery(cq).getSingleResult();
    }

    public List<Tuple> fetchWorkflowInstancesSummary(AnalyticsScope scope, AnalyticsFilter filter) {
        CriteriaBuilder cb = em.getCriteriaBuilder();
        CriteriaQuery<Tuple> cq = cb.createTupleQuery();
        Root<WorkflowInstance> wi = cq.from(WorkflowInstance.class);
        var wf = wi.join("workflow", JoinType.INNER);
        cq.multiselect(
            wf.get("id").alias("wfId"),
            wf.get("name").alias("wfName"),
            wf.get("code").alias("wfCode"),
            wf.get("status").alias("wfStatus"),
            wi.get("status").alias("instStatus"),
            wi.get("startedAt").alias("startedAt"),
            wi.get("completedAt").alias("completedAt")
        );
        List<Predicate> p = new ArrayList<>();
        p.add(cb.equal(wi.get("organizationId"), scope.organizationId()));
        if (filter.startDate() != null) {
            p.add(cb.greaterThanOrEqualTo(wi.get("startedAt"), filter.startDate()));
        }
        if (filter.endDate() != null) {
            p.add(cb.lessThanOrEqualTo(wi.get("startedAt"), filter.endDate()));
        }
        if (filter.workflowId() != null) {
            p.add(cb.equal(wf.get("id"), filter.workflowId()));
        }
        if (filter.workflowIds() != null && !filter.workflowIds().isEmpty()) {
            p.add(wf.get("id").in(filter.workflowIds()));
        }
        if (scope.forcedRequesterId() != null) {
            p.add(cb.equal(wi.get("initiatedBy").get("id"), scope.forcedRequesterId()));
        }
        cq.where(p.toArray(new Predicate[0]));
        return em.createQuery(cq).getResultList();
    }

    // -------------------------------------------------------------------------
    // SLA & Escalations
    // -------------------------------------------------------------------------

    public List<Tuple> fetchSlaRecordsSummary(AnalyticsScope scope, AnalyticsFilter filter, Instant start, Instant end) {
        CriteriaBuilder cb = em.getCriteriaBuilder();
        CriteriaQuery<Tuple> cq = cb.createTupleQuery();
        Root<SlaTrackingRecord> s = cq.from(SlaTrackingRecord.class);
        var task = s.join("task", JoinType.INNER);
        var req = s.join("request", JoinType.LEFT);
        var dept = req.join("department", JoinType.LEFT);
        var wf = s.join("workflowInstance", JoinType.INNER).join("workflow", JoinType.INNER);

        cq.multiselect(
            s.get("status").alias("status"),
            s.get("withinSla").alias("withinSla"),
            s.get("overdue").alias("overdue"),
            s.get("startedAt").alias("startedAt"),
            s.get("dueAt").alias("dueAt"),
            s.get("completedAt").alias("completedAt"),
            s.get("actualDurationSeconds").alias("actualDurationSeconds"),
            task.get("id").alias("taskId"),
            s.get("assignedUser").get("id").alias("assignedUserId"),
            dept.get("id").alias("deptId"),
            wf.get("id").alias("wfId")
        );
        List<Predicate> p = new ArrayList<>();
        p.add(cb.equal(s.get("organizationId"), scope.organizationId()));
        if (start != null) {
            p.add(cb.greaterThanOrEqualTo(s.get("startedAt"), start));
        }
        if (end != null) {
            p.add(cb.lessThanOrEqualTo(s.get("startedAt"), end));
        }
        applyDepartmentScope(cb, dept.get("id"), scope, filter, p);
        if (filter.workflowId() != null) {
            p.add(cb.equal(wf.get("id"), filter.workflowId()));
        }
        if (filter.slaStatus() != null) {
            p.add(cb.equal(s.get("status"), filter.slaStatus()));
        }
        if (filter.priority() != null) {
            p.add(cb.equal(task.get("priority"), filter.priority()));
        }
        if (scope.forcedApproverId() != null) {
            p.add(cb.equal(s.get("assignedUser").get("id"), scope.forcedApproverId()));
        }
        if (scope.forcedRequesterId() != null) {
            p.add(cb.equal(req.get("requester").get("id"), scope.forcedRequesterId()));
        }
        cq.where(p.toArray(new Predicate[0]));
        return em.createQuery(cq).getResultList();
    }

    public List<Tuple> fetchEscalationsSummary(AnalyticsScope scope, AnalyticsFilter filter) {
        CriteriaBuilder cb = em.getCriteriaBuilder();
        CriteriaQuery<Tuple> cq = cb.createTupleQuery();
        Root<EscalationRecord> e = cq.from(EscalationRecord.class);
        var task = e.join("task", JoinType.INNER);
        var step = task.join("workflowStep", JoinType.INNER);
        var wf = task.join("workflowInstance", JoinType.INNER).join("workflow", JoinType.INNER);
        var req = e.join("request", JoinType.LEFT);
        var dept = req.join("department", JoinType.LEFT);

        cq.multiselect(
            e.get("escalationLevel").alias("level"),
            e.get("escalatedAt").alias("escalatedAt"),
            dept.get("id").alias("deptId"),
            dept.get("name").alias("deptName"),
            wf.get("id").alias("wfId"),
            wf.get("name").alias("wfName"),
            step.get("name").alias("stepName")
        );
        List<Predicate> p = new ArrayList<>();
        p.add(cb.equal(e.get("organizationId"), scope.organizationId()));
        if (filter.startDate() != null) {
            p.add(cb.greaterThanOrEqualTo(e.get("escalatedAt"), filter.startDate()));
        }
        if (filter.endDate() != null) {
            p.add(cb.lessThanOrEqualTo(e.get("escalatedAt"), filter.endDate()));
        }
        applyDepartmentScope(cb, dept.get("id"), scope, filter, p);
        if (filter.workflowId() != null) {
            p.add(cb.equal(wf.get("id"), filter.workflowId()));
        }
        if (scope.forcedRequesterId() != null) {
            p.add(cb.equal(req.get("requester").get("id"), scope.forcedRequesterId()));
        }
        cq.where(p.toArray(new Predicate[0]));
        return em.createQuery(cq).getResultList();
    }

    // -------------------------------------------------------------------------
    // Predicate Builders
    // -------------------------------------------------------------------------

    private List<Predicate> requestPredicates(
        CriteriaBuilder cb,
        Root<ServiceRequest> r,
        AnalyticsScope scope,
        AnalyticsFilter filter,
        Instant start,
        Instant end
    ) {
        List<Predicate> p = new ArrayList<>();
        p.add(cb.equal(r.get("organizationId"), scope.organizationId()));
        if (start != null) {
            p.add(cb.greaterThanOrEqualTo(r.get("createdAt"), start));
        }
        if (end != null) {
            p.add(cb.lessThanOrEqualTo(r.get("createdAt"), end));
        }
        applyDepartmentScope(cb, r.get("department").get("id"), scope, filter, p);
        if (filter.workflowId() != null) {
            p.add(cb.equal(r.get("workflow").get("id"), filter.workflowId()));
        }
        if (filter.requestStatus() != null) {
            p.add(cb.equal(r.get("status"), filter.requestStatus()));
        }
        if (scope.forcedRequesterId() != null) {
            p.add(cb.equal(r.get("requester").get("id"), scope.forcedRequesterId()));
        } else if (filter.requesterId() != null) {
            p.add(cb.equal(r.get("requester").get("id"), filter.requesterId()));
        }
        return p;
    }

    private List<Predicate> approvalPredicates(
        CriteriaBuilder cb,
        Root<ApprovalRecord> a,
        jakarta.persistence.criteria.Join<?, ?> req,
        jakarta.persistence.criteria.Join<?, ?> dept,
        jakarta.persistence.criteria.Join<?, ?> wf,
        jakarta.persistence.criteria.Join<?, ?> task,
        AnalyticsScope scope,
        AnalyticsFilter filter,
        Instant start,
        Instant end
    ) {
        List<Predicate> p = new ArrayList<>();
        p.add(cb.equal(a.get("organizationId"), scope.organizationId()));
        if (start != null) {
            p.add(cb.greaterThanOrEqualTo(a.get("decidedAt"), start));
        }
        if (end != null) {
            p.add(cb.lessThanOrEqualTo(a.get("decidedAt"), end));
        }
        applyDepartmentScope(cb, dept.get("id"), scope, filter, p);
        if (filter.workflowId() != null) {
            p.add(cb.equal(wf.get("id"), filter.workflowId()));
        }
        if (filter.priority() != null) {
            p.add(cb.equal(task.get("priority"), filter.priority()));
        }
        if (scope.forcedApproverId() != null) {
            p.add(cb.equal(a.get("approver").get("id"), scope.forcedApproverId()));
        } else if (filter.approverId() != null) {
            p.add(cb.equal(a.get("approver").get("id"), filter.approverId()));
        }
        if (scope.forcedRequesterId() != null) {
            p.add(cb.equal(req.get("requester").get("id"), scope.forcedRequesterId()));
        }
        return p;
    }

    private List<Predicate> taskPredicates(
        CriteriaBuilder cb,
        Root<WorkflowTask> t,
        jakarta.persistence.criteria.Join<?, ?> dept,
        jakarta.persistence.criteria.Join<?, ?> wf,
        AnalyticsScope scope,
        AnalyticsFilter filter
    ) {
        List<Predicate> p = new ArrayList<>();
        p.add(cb.equal(t.get("organizationId"), scope.organizationId()));
        if (filter.startDate() != null) {
            p.add(cb.greaterThanOrEqualTo(t.get("createdAt"), filter.startDate()));
        }
        if (filter.endDate() != null) {
            p.add(cb.lessThanOrEqualTo(t.get("createdAt"), filter.endDate()));
        }
        applyDepartmentScope(cb, dept.get("id"), scope, filter, p);
        if (filter.workflowId() != null) {
            p.add(cb.equal(wf.get("id"), filter.workflowId()));
        }
        if (filter.priority() != null) {
            p.add(cb.equal(t.get("priority"), filter.priority()));
        }
        if (scope.forcedApproverId() != null) {
            p.add(cb.equal(t.get("assignedUser").get("id"), scope.forcedApproverId()));
        } else if (filter.approverId() != null) {
            p.add(cb.equal(t.get("assignedUser").get("id"), filter.approverId()));
        }
        return p;
    }

    private void applyDepartmentScope(
        CriteriaBuilder cb,
        Path<UUID> deptIdPath,
        AnalyticsScope scope,
        AnalyticsFilter filter,
        List<Predicate> predicates
    ) {
        if (scope.allowedDepartmentIds() != null) {
            if (scope.allowedDepartmentIds().isEmpty()) {
                predicates.add(cb.disjunction());
                return;
            }
            predicates.add(deptIdPath.in(scope.allowedDepartmentIds()));
        }
        if (filter.departmentId() != null) {
            predicates.add(cb.equal(deptIdPath, filter.departmentId()));
        }
    }
}
