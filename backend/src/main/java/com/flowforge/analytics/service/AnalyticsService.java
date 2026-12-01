package com.flowforge.analytics.service;

import com.flowforge.analytics.dto.AnalyticsFilter;
import com.flowforge.analytics.dto.ApprovalOverviewResponse;
import com.flowforge.analytics.dto.ApprovalTrendPointDto;
import com.flowforge.analytics.dto.BottleneckItemDto;
import com.flowforge.analytics.dto.DepartmentPerformanceDto;
import com.flowforge.analytics.dto.EscalationAnalyticsResponse;
import com.flowforge.analytics.dto.EscalationAnalyticsResponse.LabelCountDto;
import com.flowforge.analytics.dto.ExecutiveOverviewResponse;
import com.flowforge.analytics.dto.FunnelStageDto;
import com.flowforge.analytics.dto.KpiMetricDto;
import com.flowforge.analytics.dto.ProcessingTimeSummaryDto;
import com.flowforge.analytics.dto.RequestFunnelResponse;
import com.flowforge.analytics.dto.SlaAnalyticsOverviewResponse;
import com.flowforge.analytics.dto.SlaComplianceTrendPointDto;
import com.flowforge.analytics.dto.StagePerformanceDto;
import com.flowforge.analytics.dto.StatusDistributionItemDto;
import com.flowforge.analytics.dto.TimeSeriesPointDto;
import com.flowforge.analytics.dto.UserWorkloadDto;
import com.flowforge.analytics.dto.WorkflowPerformanceDto;
import com.flowforge.analytics.dto.WorkloadDistributionResponse;
import com.flowforge.analytics.repository.AnalyticsQueryRepository;
import com.flowforge.approval.ApprovalDecision;
import com.flowforge.request.RequestStatus;
import com.flowforge.security.CustomUserDetails;
import com.flowforge.sla.SlaStatus;
import com.flowforge.task.TaskStatus;
import com.flowforge.workflow.WorkflowStatus;
import com.flowforge.workflowengine.InstanceStatus;
import jakarta.persistence.Tuple;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.WeekFields;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AnalyticsService {

    private static final int BOTTLENECK_LOW_SAMPLE_THRESHOLD = 3;
    private static final Set<RequestStatus> PENDING_REQUEST_STATUSES = EnumSet.of(
        RequestStatus.SUBMITTED,
        RequestStatus.IN_PROGRESS,
        RequestStatus.WAITING_FOR_APPROVAL,
        RequestStatus.CHANGES_REQUESTED,
        RequestStatus.INFORMATION_REQUESTED
    );

    private final AnalyticsQueryRepository queryRepo;
    private final AnalyticsScopeResolver scopeResolver;

    public ExecutiveOverviewResponse getExecutiveOverview(CustomUserDetails principal, AnalyticsFilter filter) {
        AnalyticsScope scope = scopeResolver.resolve(principal, filter);
        Instant start = filter.startDate();
        Instant end = filter.endDate();
        Instant prevStart = filter.previousStartDate();
        Instant prevEnd = filter.previousEndDate();

        List<Tuple> currentReqs = queryRepo.fetchRequestTrendPoints(scope, filter);
        // Previous period request count
        long prevTotalReqs = queryRepo.countRequests(scope, filter, prevStart, prevEnd);

        Instant monthStart = LocalDate.now(ZoneOffset.UTC).withDayOfMonth(1).atStartOfDay().toInstant(ZoneOffset.UTC);
        Instant prevMonthStart = LocalDate.now(ZoneOffset.UTC).minusMonths(1).withDayOfMonth(1)
            .atStartOfDay().toInstant(ZoneOffset.UTC);
        long thisMonthReqs = queryRepo.countRequests(scope, filter, monthStart, Instant.now());
        long prevMonthReqs = queryRepo.countRequests(scope, filter, prevMonthStart, monthStart);

        long totalReqs = currentReqs.size();
        long pendingCount = 0;
        long completedCount = 0;
        long rejectedCount = 0;
        long cancelledCount = 0;
        for (Tuple t : currentReqs) {
            RequestStatus st = t.get("status", RequestStatus.class);
            if (PENDING_REQUEST_STATUSES.contains(st)) pendingCount++;
            if (st == RequestStatus.COMPLETED || st == RequestStatus.APPROVED) completedCount++;
            if (st == RequestStatus.REJECTED) rejectedCount++;
            if (st == RequestStatus.CANCELLED) cancelledCount++;
        }

        double avgCompletionHours = avgDurationHours(queryRepo.fetchRequestDurationPairs(scope, filter, start, end));
        double prevAvgCompletionHours = avgDurationHours(queryRepo.fetchRequestDurationPairs(scope, filter, prevStart, prevEnd));

        List<Tuple> curApprovals = queryRepo.fetchApprovalRecordsSummary(scope, filter, start, end);
        List<Tuple> prevApprovals = queryRepo.fetchApprovalRecordsSummary(scope, filter, prevStart, prevEnd);
        double avgApprovalHours = avgApprovalHoursFromTuples(curApprovals);
        double prevAvgApprovalHours = avgApprovalHoursFromTuples(prevApprovals);

        List<Tuple> curSla = queryRepo.fetchSlaRecordsSummary(scope, filter, start, end);
        List<Tuple> prevSla = queryRepo.fetchSlaRecordsSummary(scope, filter, prevStart, prevEnd);
        SlaCounts curSlaCounts = summarizeSla(curSla);
        SlaCounts prevSlaCounts = summarizeSla(prevSla);

        long activeWorkflows = queryRepo.countActiveWorkflows(scope.organizationId());
        long activeUsers = queryRepo.countActiveUsers(scope.organizationId());

        List<KpiMetricDto> kpis = List.of(
            KpiMetricDto.of("totalRequests", "Total Requests", totalReqs, prevTotalReqs, "count",
                "Total requests created in the selected period compared with the previous equivalent period."),
            KpiMetricDto.of("submittedThisMonth", "Submitted This Month", thisMonthReqs, prevMonthReqs, "count",
                "Requests created since the 1st of the current UTC month compared with last month."),
            KpiMetricDto.of("pendingRequests", "Pending Requests", pendingCount, 0, "count",
                "Requests currently in SUBMITTED, IN_PROGRESS, WAITING_FOR_APPROVAL, or revision states."),
            KpiMetricDto.of("completedRequests", "Completed Requests", completedCount, 0, "count",
                "Requests that reached APPROVED or COMPLETED status in the selected period."),
            KpiMetricDto.of("rejectedRequests", "Rejected Requests", rejectedCount, 0, "count",
                "Requests rejected during approval in the selected period."),
            KpiMetricDto.of("cancelledRequests", "Cancelled Requests", cancelledCount, 0, "count",
                "Requests cancelled before completion in the selected period."),
            KpiMetricDto.of("avgApprovalHours", "Avg Approval Time", avgApprovalHours, prevAvgApprovalHours, "hrs",
                "Average elapsed hours from task assignment to approval decision."),
            KpiMetricDto.of("avgCompletionHours", "Avg Completion Time", avgCompletionHours, prevAvgCompletionHours, "hrs",
                "Average elapsed hours from request submission to completion."),
            KpiMetricDto.of("slaComplianceRate", "SLA Compliance", curSlaCounts.complianceRate, prevSlaCounts.complianceRate, "%",
                "Percentage of completed SLA records finished on or before their due timestamp."),
            KpiMetricDto.of("slaBreachCount", "SLA Breaches", curSlaCounts.breached, prevSlaCounts.breached, "count",
                "Number of SLA tracking records marked overdue or completed past deadline."),
            KpiMetricDto.of("activeWorkflows", "Active Workflows", activeWorkflows, activeWorkflows, "count",
                "Published workflows currently available for request submission."),
            KpiMetricDto.of("activeUsers", "Active Users", activeUsers, activeUsers, "count",
                "Active user accounts in the organization.")
        );

        return new ExecutiveOverviewResponse(start, end, "UTC", kpis);
    }

    // -------------------------------------------------------------------------
    // Request Analytics
    // -------------------------------------------------------------------------

    public List<TimeSeriesPointDto> getRequestTrends(CustomUserDetails principal, AnalyticsFilter filter) {
        AnalyticsScope scope = scopeResolver.resolve(principal, filter);
        List<Tuple> rows = queryRepo.fetchRequestTrendPoints(scope, filter);

        Map<String, long[]> buckets = new TreeMap<>();
        for (Tuple t : rows) {
            RequestStatus status = t.get("status", RequestStatus.class);
            Instant ts = t.get("submittedAt", Instant.class);
            if (ts == null) ts = t.get("createdAt", Instant.class);
            if (ts == null) continue;
            String bucket = formatBucket(ts, filter.groupBy());
            long[] counts = buckets.computeIfAbsent(bucket, k -> new long[4]);
            if (status != RequestStatus.DRAFT) counts[0]++;
            if (status == RequestStatus.COMPLETED || status == RequestStatus.APPROVED) counts[1]++;
            else if (status == RequestStatus.REJECTED) counts[2]++;
            else if (status == RequestStatus.CANCELLED) counts[3]++;
        }

        List<TimeSeriesPointDto> result = new ArrayList<>();
        for (Map.Entry<String, long[]> e : buckets.entrySet()) {
            long[] c = e.getValue();
            result.add(new TimeSeriesPointDto(e.getKey(), c[0], c[1], c[2], c[3]));
        }
        return result;
    }

    public List<StatusDistributionItemDto> getRequestStatusDistribution(CustomUserDetails principal, AnalyticsFilter filter) {
        AnalyticsScope scope = scopeResolver.resolve(principal, filter);
        List<Tuple> grouped = queryRepo.countRequestsGroupedByStatus(scope, filter);
        long total = grouped.stream().mapToLong(t -> t.get("cnt", Long.class)).sum();
        List<StatusDistributionItemDto> items = new ArrayList<>();
        for (Tuple t : grouped) {
            RequestStatus st = t.get("status", RequestStatus.class);
            long cnt = t.get("cnt", Long.class);
            items.add(new StatusDistributionItemDto(st.name(), cnt, safePercent(cnt, total)));
        }
        return items;
    }

    public RequestFunnelResponse getRequestFunnel(CustomUserDetails principal, AnalyticsFilter filter) {
        AnalyticsScope scope = scopeResolver.resolve(principal, filter);
        List<Tuple> rows = queryRepo.fetchRequestTrendPoints(scope, filter);

        long submitted = 0;
        long inReview = 0;
        long approvedOrDone = 0;
        long completed = 0;
        long rejected = 0;
        List<Double> completionHours = new ArrayList<>();

        for (Tuple t : rows) {
            RequestStatus st = t.get("status", RequestStatus.class);
            if (st == RequestStatus.DRAFT) continue;
            submitted++;
            if (st == RequestStatus.IN_PROGRESS || st == RequestStatus.WAITING_FOR_APPROVAL
                || st == RequestStatus.CHANGES_REQUESTED || st == RequestStatus.INFORMATION_REQUESTED
                || st == RequestStatus.APPROVED || st == RequestStatus.COMPLETED || st == RequestStatus.REJECTED) {
                inReview++;
            }
            if (st == RequestStatus.APPROVED || st == RequestStatus.COMPLETED) {
                approvedOrDone++;
            }
            if (st == RequestStatus.COMPLETED) {
                completed++;
            }
            if (st == RequestStatus.REJECTED) {
                rejected++;
            }
            Instant sub = t.get("submittedAt", Instant.class);
            Instant comp = t.get("completedAt", Instant.class);
            if (sub != null && comp != null && !comp.isBefore(sub)) {
                completionHours.add(Duration.between(sub, comp).toMinutes() / 60.0);
            }
        }

        double avgApprovalHrs = avgApprovalHoursFromTuples(
            queryRepo.fetchApprovalRecordsSummary(scope, filter, filter.startDate(), filter.endDate())
        );
        double avgTotalHrs = mean(completionHours);

        List<FunnelStageDto> stages = List.of(
            new FunnelStageDto("SUBMITTED", submitted, submitted > 0 ? 100.0 : 0.0, 0.0),
            new FunnelStageDto("IN_REVIEW", inReview, safePercent(inReview, submitted), avgApprovalHrs),
            new FunnelStageDto("APPROVED", approvedOrDone, safePercent(approvedOrDone, submitted), avgApprovalHrs),
            new FunnelStageDto("COMPLETED", completed, safePercent(completed, submitted), avgTotalHrs)
        );
        return new RequestFunnelResponse(
            stages,
            safePercent(completed, submitted),
            safePercent(rejected, submitted),
            submitted
        );
    }

    public ProcessingTimeSummaryDto getProcessingTimeSummary(CustomUserDetails principal, AnalyticsFilter filter) {
        AnalyticsScope scope = scopeResolver.resolve(principal, filter);
        List<Tuple> pairs = queryRepo.fetchRequestDurationPairs(scope, filter, filter.startDate(), filter.endDate());
        List<Double> hours = new ArrayList<>();
        for (Tuple t : pairs) {
            Instant s = t.get("startTs", Instant.class);
            Instant e = t.get("endTs", Instant.class);
            if (s != null && e != null && !e.isBefore(s)) {
                hours.add(Duration.between(s, e).toMinutes() / 60.0);
            }
        }
        double avgApp = avgApprovalHoursFromTuples(
            queryRepo.fetchApprovalRecordsSummary(scope, filter, filter.startDate(), filter.endDate())
        );
        return new ProcessingTimeSummaryDto(mean(hours), median(hours), avgApp, hours.size());
    }

    // -------------------------------------------------------------------------
    // Approval Analytics & Bottlenecks
    // -------------------------------------------------------------------------

    public ApprovalOverviewResponse getApprovalOverview(CustomUserDetails principal, AnalyticsFilter filter) {
        AnalyticsScope scope = scopeResolver.resolve(principal, filter);
        List<Tuple> rows = queryRepo.fetchApprovalRecordsSummary(scope, filter, filter.startDate(), filter.endDate());

        long approved = 0, rejected = 0, sentBack = 0, delegated = 0, infoReq = 0;
        List<Double> waitHours = new ArrayList<>();

        for (Tuple t : rows) {
            ApprovalDecision dec = t.get("decision", ApprovalDecision.class);
            switch (dec) {
                case APPROVED -> approved++;
                case REJECTED -> rejected++;
                case SENT_BACK -> sentBack++;
                case DELEGATED -> delegated++;
                case INFORMATION_REQUESTED -> infoReq++;
            }
            Instant assigned = t.get("assignedAt", Instant.class);
            Instant decided = t.get("decidedAt", Instant.class);
            if (assigned != null && decided != null && !decided.isBefore(assigned)) {
                waitHours.add(Duration.between(assigned, decided).toMinutes() / 60.0);
            }
        }

        List<Tuple> tasks = queryRepo.fetchTaskSummaryRows(scope, filter);
        long pendingCount = 0;
        double longestPending = 0.0;
        Instant now = Instant.now();
        for (Tuple t : tasks) {
            TaskStatus st = t.get("status", TaskStatus.class);
            if (st == TaskStatus.PENDING || st == TaskStatus.IN_PROGRESS) {
                pendingCount++;
                Instant start = t.get("assignedAt", Instant.class);
                if (start == null) start = t.get("createdAt", Instant.class);
                if (start != null && !now.isBefore(start)) {
                    longestPending = Math.max(longestPending, Duration.between(start, now).toMinutes() / 60.0);
                }
            }
        }

        long total = rows.size();
        return new ApprovalOverviewResponse(
            total,
            approved,
            rejected,
            sentBack,
            delegated,
            infoReq,
            safePercent(approved, total),
            safePercent(rejected, total),
            mean(waitHours),
            median(waitHours),
            pendingCount,
            round2(longestPending)
        );
    }

    public List<ApprovalTrendPointDto> getApprovalTrends(CustomUserDetails principal, AnalyticsFilter filter) {
        AnalyticsScope scope = scopeResolver.resolve(principal, filter);
        List<Tuple> rows = queryRepo.fetchApprovalRecordsSummary(scope, filter, filter.startDate(), filter.endDate());
        Map<String, long[]> buckets = new TreeMap<>();
        for (Tuple t : rows) {
            ApprovalDecision dec = t.get("decision", ApprovalDecision.class);
            Instant decidedAt = t.get("decidedAt", Instant.class);
            if (decidedAt == null) continue;
            String bucket = formatBucket(decidedAt, filter.groupBy());
            long[] counts = buckets.computeIfAbsent(bucket, k -> new long[3]);
            if (dec == ApprovalDecision.APPROVED) counts[0]++;
            else if (dec == ApprovalDecision.REJECTED) counts[1]++;
            else if (dec == ApprovalDecision.SENT_BACK) counts[2]++;
        }
        return buckets.entrySet().stream()
            .map(e -> new ApprovalTrendPointDto(e.getKey(), e.getValue()[0], e.getValue()[1], e.getValue()[2]))
            .toList();
    }

    public List<BottleneckItemDto> getApprovalBottlenecks(CustomUserDetails principal, AnalyticsFilter filter) {
        AnalyticsScope scope = scopeResolver.resolve(principal, filter);
        List<Tuple> approvals = queryRepo.fetchApprovalRecordsSummary(scope, filter, filter.startDate(), filter.endDate());
        List<Tuple> tasks = queryRepo.fetchTaskSummaryRows(scope, filter);
        List<Tuple> slas = queryRepo.fetchSlaRecordsSummary(scope, filter, filter.startDate(), filter.endDate());

        Map<UUID, List<Double>> waitByStep = new HashMap<>();
        Map<UUID, String> stepNameMap = new HashMap<>();
        Map<UUID, UUID> stepWfIdMap = new HashMap<>();
        Map<UUID, String> wfNameMap = new HashMap<>();
        Map<UUID, String> deptNameMap = new HashMap<>();

        for (Tuple t : approvals) {
            UUID stepId = t.get("stepId", UUID.class);
            stepNameMap.put(stepId, t.get("stepName", String.class));
            UUID wfId = t.get("wfId", UUID.class);
            stepWfIdMap.put(stepId, wfId);
            wfNameMap.put(wfId, t.get("wfName", String.class));
            String dName = t.get("deptName", String.class);
            if (dName != null) deptNameMap.putIfAbsent(stepId, dName);

            Instant assigned = t.get("assignedAt", Instant.class);
            Instant decided = t.get("decidedAt", Instant.class);
            if (assigned != null && decided != null && !decided.isBefore(assigned)) {
                waitByStep.computeIfAbsent(stepId, k -> new ArrayList<>())
                    .add(Duration.between(assigned, decided).toMinutes() / 60.0);
            }
        }

        Map<UUID, Long> pendingByStep = new HashMap<>();
        Map<UUID, UUID> taskToStep = new HashMap<>();
        for (Tuple t : tasks) {
            UUID stepId = t.get("stepId", UUID.class);
            UUID taskId = t.get("taskId", UUID.class);
            taskToStep.put(taskId, stepId);
            stepNameMap.putIfAbsent(stepId, t.get("stepName", String.class));
            UUID wfId = t.get("wfId", UUID.class);
            stepWfIdMap.putIfAbsent(stepId, wfId);
            wfNameMap.putIfAbsent(wfId, t.get("wfName", String.class));
            String dName = t.get("deptName", String.class);
            if (dName != null) deptNameMap.putIfAbsent(stepId, dName);

            TaskStatus st = t.get("status", TaskStatus.class);
            if (st == TaskStatus.PENDING || st == TaskStatus.IN_PROGRESS) {
                pendingByStep.merge(stepId, 1L, (x, y) -> x + y);
            }
        }

        Map<UUID, Long> breachesByStep = new HashMap<>();
        for (Tuple s : slas) {
            Boolean overdue = s.get("overdue", Boolean.class);
            if (Boolean.TRUE.equals(overdue)) {
                UUID taskId = s.get("taskId", UUID.class);
                UUID stepId = taskToStep.get(taskId);
                if (stepId != null) {
                    breachesByStep.merge(stepId, 1L, (x, y) -> x + y);
                }
            }
        }

        List<BottleneckItemDto> result = new ArrayList<>();
        for (UUID stepId : stepNameMap.keySet()) {
            List<Double> waits = waitByStep.getOrDefault(stepId, List.of());
            long pending = pendingByStep.getOrDefault(stepId, 0L);
            long breaches = breachesByStep.getOrDefault(stepId, 0L);
            long sample = waits.size() + pending;
            if (sample == 0) continue;
            UUID wfId = stepWfIdMap.get(stepId);
            result.add(new BottleneckItemDto(
                wfId,
                wfNameMap.getOrDefault(wfId, "Workflow"),
                stepId,
                stepNameMap.get(stepId),
                deptNameMap.getOrDefault(stepId, "Organization-wide"),
                mean(waits),
                pending,
                breaches,
                sample,
                sample < BOTTLENECK_LOW_SAMPLE_THRESHOLD
            ));
        }

        result.sort(Comparator
            .comparingLong((BottleneckItemDto b) -> b.breachCount()).reversed()
            .thenComparingLong((BottleneckItemDto b) -> b.pendingCount()).reversed()
            .thenComparingDouble((BottleneckItemDto b) -> b.avgWaitingHours()).reversed());
        return result;
    }

    public List<StagePerformanceDto> getStagePerformance(CustomUserDetails principal, AnalyticsFilter filter) {
        AnalyticsScope scope = scopeResolver.resolve(principal, filter);
        List<Tuple> approvals = queryRepo.fetchApprovalRecordsSummary(scope, filter, filter.startDate(), filter.endDate());

        Map<UUID, List<Double>> hoursByStep = new HashMap<>();
        Map<UUID, long[]> countsByStep = new HashMap<>();
        Map<UUID, String> stepNameMap = new HashMap<>();
        Map<UUID, UUID> stepWfMap = new HashMap<>();
        Map<UUID, String> wfNameMap = new HashMap<>();

        for (Tuple t : approvals) {
            UUID stepId = t.get("stepId", UUID.class);
            UUID wfId = t.get("wfId", UUID.class);
            stepNameMap.put(stepId, t.get("stepName", String.class));
            stepWfMap.put(stepId, wfId);
            wfNameMap.put(wfId, t.get("wfName", String.class));

            long[] c = countsByStep.computeIfAbsent(stepId, k -> new long[2]);
            c[0]++;
            if (t.get("decision", ApprovalDecision.class) == ApprovalDecision.REJECTED) {
                c[1]++;
            }
            Instant assigned = t.get("assignedAt", Instant.class);
            Instant decided = t.get("decidedAt", Instant.class);
            if (assigned != null && decided != null && !decided.isBefore(assigned)) {
                hoursByStep.computeIfAbsent(stepId, k -> new ArrayList<>())
                    .add(Duration.between(assigned, decided).toMinutes() / 60.0);
            }
        }

        List<StagePerformanceDto> list = new ArrayList<>();
        for (UUID stepId : stepNameMap.keySet()) {
            long[] c = countsByStep.get(stepId);
            UUID wfId = stepWfMap.get(stepId);
            list.add(new StagePerformanceDto(
                wfId,
                wfNameMap.get(wfId),
                stepId,
                stepNameMap.get(stepId),
                mean(hoursByStep.getOrDefault(stepId, List.of())),
                c[0],
                safePercent(c[1], c[0])
            ));
        }
        list.sort(Comparator.comparingDouble((StagePerformanceDto s) -> s.avgHours()).reversed());
        return list;
    }

    // -------------------------------------------------------------------------
    // Workflow & Department Performance
    // -------------------------------------------------------------------------

    public List<WorkflowPerformanceDto> getWorkflowPerformance(CustomUserDetails principal, AnalyticsFilter filter) {
        AnalyticsScope scope = scopeResolver.resolve(principal, filter);
        List<Tuple> instances = queryRepo.fetchWorkflowInstancesSummary(scope, filter);
        List<Tuple> slas = queryRepo.fetchSlaRecordsSummary(scope, filter, filter.startDate(), filter.endDate());
        List<Tuple> approvals = queryRepo.fetchApprovalRecordsSummary(scope, filter, filter.startDate(), filter.endDate());

        Map<UUID, String> wfNames = new HashMap<>();
        Map<UUID, String> wfCodes = new HashMap<>();
        Map<UUID, String> wfStatuses = new HashMap<>();
        Map<UUID, long[]> counts = new HashMap<>(); // total, completed, rejected, running, failed
        Map<UUID, List<Double>> durations = new HashMap<>();

        for (Tuple t : instances) {
            UUID wfId = t.get("wfId", UUID.class);
            wfNames.put(wfId, t.get("wfName", String.class));
            wfCodes.put(wfId, t.get("wfCode", String.class));
            wfStatuses.put(wfId, t.get("wfStatus", WorkflowStatus.class).name());

            long[] c = counts.computeIfAbsent(wfId, k -> new long[5]);
            c[0]++;
            InstanceStatus st = t.get("instStatus", InstanceStatus.class);
            if (st == InstanceStatus.COMPLETED) c[1]++;
            else if (st == InstanceStatus.REJECTED) c[2]++;
            else if (st == InstanceStatus.RUNNING || st == InstanceStatus.WAITING_FOR_APPROVAL) c[3]++;
            else if (st == InstanceStatus.FAILED) c[4]++;

            Instant s = t.get("startedAt", Instant.class);
            Instant e = t.get("completedAt", Instant.class);
            if (s != null && e != null && !e.isBefore(s)) {
                durations.computeIfAbsent(wfId, k -> new ArrayList<>())
                    .add(Duration.between(s, e).toMinutes() / 60.0);
            }
        }

        Map<UUID, long[]> slaByWf = new HashMap<>(); // completed, withinSla
        for (Tuple s : slas) {
            UUID wfId = s.get("wfId", UUID.class);
            SlaStatus st = s.get("status", SlaStatus.class);
            if (st == SlaStatus.COMPLETED) {
                long[] sc = slaByWf.computeIfAbsent(wfId, k -> new long[2]);
                sc[0]++;
                if (Boolean.TRUE.equals(s.get("withinSla", Boolean.class))) {
                    sc[1]++;
                }
            }
        }

        Map<UUID, Long> approvalDecisionsByWf = new HashMap<>();
        for (Tuple a : approvals) {
            UUID wfId = a.get("wfId", UUID.class);
            approvalDecisionsByWf.merge(wfId, 1L, (x, y) -> x + y);
        }

        List<WorkflowPerformanceDto> list = new ArrayList<>();
        for (UUID wfId : wfNames.keySet()) {
            long[] c = counts.get(wfId);
            long[] sc = slaByWf.getOrDefault(wfId, new long[2]);
            long appCount = approvalDecisionsByWf.getOrDefault(wfId, 0L);
            double avgStages = c[0] > 0 ? round2((double) appCount / c[0]) : 0.0;
            list.add(new WorkflowPerformanceDto(
                wfId,
                wfNames.get(wfId),
                wfCodes.get(wfId),
                wfStatuses.get(wfId),
                c[0], c[1], c[2], c[3], c[4],
                mean(durations.getOrDefault(wfId, List.of())),
                sc[0] > 0 ? safePercent(sc[1], sc[0]) : 100.0,
                safePercent(c[2], c[0]),
                safePercent(c[1], c[0]),
                avgStages,
                c[3]
            ));
        }
        list.sort(Comparator.comparingLong((WorkflowPerformanceDto w) -> w.totalExecutions()).reversed());
        return list;
    }

    public List<DepartmentPerformanceDto> getDepartmentPerformance(CustomUserDetails principal, AnalyticsFilter filter) {
        AnalyticsScope scope = scopeResolver.resolve(principal, filter);
        scopeResolver.requireManagerOrAdmin(scope, "department analytics");

        List<Tuple> reqRows = queryRepo.fetchDepartmentRequestStats(scope, filter);
        List<Tuple> slaRows = queryRepo.fetchSlaRecordsSummary(scope, filter, filter.startDate(), filter.endDate());
        List<Tuple> appRows = queryRepo.fetchApprovalRecordsSummary(scope, filter, filter.startDate(), filter.endDate());

        Map<UUID, String> deptNames = new HashMap<>();
        Map<UUID, long[]> counts = new HashMap<>(); // total, awaiting, completed, rejected
        Map<UUID, List<Double>> procHours = new HashMap<>();
        UUID unassignedKey = new UUID(0L, 0L);

        for (Tuple t : reqRows) {
            UUID dId = t.get("deptId", UUID.class);
            UUID key = dId != null ? dId : unassignedKey;
            deptNames.putIfAbsent(key, dId != null ? t.get("deptName", String.class) : "Unassigned Department");

            long[] c = counts.computeIfAbsent(key, k -> new long[4]);
            c[0]++;
            RequestStatus st = t.get("status", RequestStatus.class);
            if (PENDING_REQUEST_STATUSES.contains(st)) c[1]++;
            else if (st == RequestStatus.COMPLETED || st == RequestStatus.APPROVED) c[2]++;
            else if (st == RequestStatus.REJECTED) c[3]++;

            Instant sub = t.get("submittedAt", Instant.class);
            Instant comp = t.get("completedAt", Instant.class);
            if (sub != null && comp != null && !comp.isBefore(sub)) {
                procHours.computeIfAbsent(key, k -> new ArrayList<>())
                    .add(Duration.between(sub, comp).toMinutes() / 60.0);
            }
        }

        Map<UUID, long[]> slaByDept = new HashMap<>(); // completed, within, breaches
        for (Tuple s : slaRows) {
            UUID dId = s.get("deptId", UUID.class);
            UUID key = dId != null ? dId : unassignedKey;
            long[] sc = slaByDept.computeIfAbsent(key, k -> new long[3]);
            if (Boolean.TRUE.equals(s.get("overdue", Boolean.class))) sc[2]++;
            if (s.get("status", SlaStatus.class) == SlaStatus.COMPLETED) {
                sc[0]++;
                if (Boolean.TRUE.equals(s.get("withinSla", Boolean.class))) sc[1]++;
            }
        }

        Map<UUID, List<Double>> appHoursByDept = new HashMap<>();
        for (Tuple a : appRows) {
            UUID dId = a.get("deptId", UUID.class);
            UUID key = dId != null ? dId : unassignedKey;
            Instant assigned = a.get("assignedAt", Instant.class);
            Instant decided = a.get("decidedAt", Instant.class);
            if (assigned != null && decided != null && !decided.isBefore(assigned)) {
                appHoursByDept.computeIfAbsent(key, k -> new ArrayList<>())
                    .add(Duration.between(assigned, decided).toMinutes() / 60.0);
            }
        }

        List<DepartmentPerformanceDto> result = new ArrayList<>();
        for (UUID key : counts.keySet()) {
            long[] c = counts.get(key);
            long[] sc = slaByDept.getOrDefault(key, new long[3]);
            result.add(new DepartmentPerformanceDto(
                key.equals(unassignedKey) ? null : key,
                deptNames.get(key),
                c[0], c[1], c[2], c[3],
                mean(procHours.getOrDefault(key, List.of())),
                mean(appHoursByDept.getOrDefault(key, List.of())),
                sc[0] > 0 ? safePercent(sc[1], sc[0]) : 100.0,
                sc[2],
                c[1],
                c[0]
            ));
        }
        result.sort(Comparator.comparingLong((DepartmentPerformanceDto d) -> d.totalRequests()).reversed());
        return result;
    }

    // -------------------------------------------------------------------------
    // SLA & Escalations
    // -------------------------------------------------------------------------

    public SlaAnalyticsOverviewResponse getSlaOverview(CustomUserDetails principal, AnalyticsFilter filter) {
        AnalyticsScope scope = scopeResolver.resolve(principal, filter);
        List<Tuple> rows = queryRepo.fetchSlaRecordsSummary(scope, filter, filter.startDate(), filter.endDate());
        List<Tuple> escalations = queryRepo.fetchEscalationsSummary(scope, filter);

        long active = 0, warning = 0, overdue = 0, paused = 0, completed = 0, cancelled = 0;
        long withinSla = 0, breached = 0;
        List<Double> completionHours = new ArrayList<>();
        List<Double> overdueHours = new ArrayList<>();
        Instant now = Instant.now();

        for (Tuple r : rows) {
            SlaStatus st = r.get("status", SlaStatus.class);
            switch (st) {
                case ACTIVE -> active++;
                case WARNING -> warning++;
                case OVERDUE -> overdue++;
                case PAUSED -> paused++;
                case COMPLETED -> completed++;
                case CANCELLED -> cancelled++;
            }
            if (Boolean.TRUE.equals(r.get("overdue", Boolean.class))) {
                breached++;
                Instant due = r.get("dueAt", Instant.class);
                Instant end = r.get("completedAt", Instant.class);
                if (end == null) end = now;
                if (due != null && !end.isBefore(due)) {
                    overdueHours.add(Duration.between(due, end).toMinutes() / 60.0);
                }
            }
            if (st == SlaStatus.COMPLETED) {
                if (Boolean.TRUE.equals(r.get("withinSla", Boolean.class))) {
                    withinSla++;
                }
                Long secs = r.get("actualDurationSeconds", Long.class);
                if (secs != null && secs >= 0) {
                    completionHours.add(secs / 3600.0);
                }
            }
        }

        long total = rows.size();
        List<StatusDistributionItemDto> dist = List.of(
            new StatusDistributionItemDto("ACTIVE", active, safePercent(active, total)),
            new StatusDistributionItemDto("WARNING", warning, safePercent(warning, total)),
            new StatusDistributionItemDto("OVERDUE", overdue, safePercent(overdue, total)),
            new StatusDistributionItemDto("PAUSED", paused, safePercent(paused, total)),
            new StatusDistributionItemDto("COMPLETED", completed, safePercent(completed, total)),
            new StatusDistributionItemDto("CANCELLED", cancelled, safePercent(cancelled, total))
        );

        return new SlaAnalyticsOverviewResponse(
            total, active, warning, overdue, paused, completed, cancelled,
            withinSla, breached,
            completed > 0 ? safePercent(withinSla, completed) : (breached > 0 ? 0.0 : 100.0),
            mean(completionHours),
            mean(overdueHours),
            escalations.size(),
            dist
        );
    }

    public List<SlaComplianceTrendPointDto> getSlaComplianceTrends(CustomUserDetails principal, AnalyticsFilter filter) {
        AnalyticsScope scope = scopeResolver.resolve(principal, filter);
        List<Tuple> rows = queryRepo.fetchSlaRecordsSummary(scope, filter, filter.startDate(), filter.endDate());
        Map<String, long[]> buckets = new TreeMap<>(); // total, within, breached

        for (Tuple r : rows) {
            Instant startedAt = r.get("startedAt", Instant.class);
            if (startedAt == null) continue;
            String bucket = formatBucket(startedAt, filter.groupBy());
            long[] c = buckets.computeIfAbsent(bucket, k -> new long[3]);
            c[0]++;
            if (Boolean.TRUE.equals(r.get("withinSla", Boolean.class))) c[1]++;
            if (Boolean.TRUE.equals(r.get("overdue", Boolean.class))) c[2]++;
        }

        List<SlaComplianceTrendPointDto> list = new ArrayList<>();
        for (Map.Entry<String, long[]> e : buckets.entrySet()) {
            long[] c = e.getValue();
            long evaluated = c[1] + c[2];
            list.add(new SlaComplianceTrendPointDto(
                e.getKey(),
                c[0],
                c[1],
                c[2],
                evaluated > 0 ? safePercent(c[1], evaluated) : 100.0
            ));
        }
        return list;
    }

    public EscalationAnalyticsResponse getEscalationAnalytics(CustomUserDetails principal, AnalyticsFilter filter) {
        AnalyticsScope scope = scopeResolver.resolve(principal, filter);
        List<Tuple> rows = queryRepo.fetchEscalationsSummary(scope, filter);

        Map<String, Long> byLevel = new TreeMap<>();
        Map<String, Long> byDept = new HashMap<>();
        Map<String, Long> byWf = new HashMap<>();
        Map<String, Long> overTime = new TreeMap<>();
        Map<String, Long> topSteps = new HashMap<>();

        for (Tuple t : rows) {
            Integer lvl = t.get("level", Integer.class);
            byLevel.merge("Level " + lvl, 1L, (x, y) -> x + y);

            String dept = t.get("deptName", String.class);
            byDept.merge(dept != null ? dept : "Unassigned", 1L, (x, y) -> x + y);

            String wf = t.get("wfName", String.class);
            byWf.merge(wf != null ? wf : "Unknown", 1L, (x, y) -> x + y);

            Instant at = t.get("escalatedAt", Instant.class);
            if (at != null) {
                overTime.merge(formatBucket(at, filter.groupBy()), 1L, (x, y) -> x + y);
            }

            String step = t.get("stepName", String.class);
            topSteps.merge(step != null ? step : "Unknown", 1L, (x, y) -> x + y);
        }

        return new EscalationAnalyticsResponse(
            rows.size(),
            toLabelCounts(byLevel, false),
            toLabelCounts(byDept, true),
            toLabelCounts(byWf, true),
            toLabelCounts(overTime, false),
            toLabelCounts(topSteps, true)
        );
    }

    // -------------------------------------------------------------------------
    // Team & User Workload
    // -------------------------------------------------------------------------

    public WorkloadDistributionResponse getWorkloadDistribution(CustomUserDetails principal, AnalyticsFilter filter) {
        AnalyticsScope scope = scopeResolver.resolve(principal, filter);
        scopeResolver.requireManagerOrAdmin(scope, "team workload analytics");

        List<Tuple> tasks = queryRepo.fetchTaskSummaryRows(scope, filter);
        List<Tuple> slas = queryRepo.fetchSlaRecordsSummary(scope, filter, filter.startDate(), filter.endDate());

        Map<UUID, Boolean> taskOverdueMap = new HashMap<>();
        Map<UUID, Boolean> taskWithinSlaMap = new HashMap<>();
        for (Tuple s : slas) {
            UUID taskId = s.get("taskId", UUID.class);
            taskOverdueMap.put(taskId, Boolean.TRUE.equals(s.get("overdue", Boolean.class)));
            if (s.get("status", SlaStatus.class) == SlaStatus.COMPLETED) {
                taskWithinSlaMap.put(taskId, Boolean.TRUE.equals(s.get("withinSla", Boolean.class)));
            }
        }

        long unassignedTasks = 0;
        long roleQueueTasks = 0;
        Map<UUID, String> userNames = new HashMap<>();
        Map<UUID, String> userDepts = new HashMap<>();
        Map<UUID, long[]> counts = new HashMap<>(); // assigned, completed, pending, overdue, slaCompleted, slaWithin
        Map<UUID, List<Double>> procHours = new HashMap<>();

        for (Tuple t : tasks) {
            UUID taskId = t.get("taskId", UUID.class);
            UUID userId = t.get("userId", UUID.class);
            UUID roleId = t.get("roleId", UUID.class);
            TaskStatus st = t.get("status", TaskStatus.class);

            if (userId == null) {
                if (st == TaskStatus.PENDING || st == TaskStatus.IN_PROGRESS) {
                    unassignedTasks++;
                    if (roleId != null) roleQueueTasks++;
                }
                continue;
            }

            userNames.putIfAbsent(userId, t.get("userName", String.class));
            String dName = t.get("deptName", String.class);
            if (dName != null) userDepts.putIfAbsent(userId, dName);

            long[] c = counts.computeIfAbsent(userId, k -> new long[6]);
            c[0]++;
            if (st == TaskStatus.COMPLETED) c[1]++;
            else if (st == TaskStatus.PENDING || st == TaskStatus.IN_PROGRESS) c[2]++;

            if (Boolean.TRUE.equals(taskOverdueMap.get(taskId))) {
                c[3]++;
            }
            Boolean within = taskWithinSlaMap.get(taskId);
            if (within != null) {
                c[4]++;
                if (within) c[5]++;
            }

            Instant assignedAt = t.get("assignedAt", Instant.class);
            Instant completedAt = t.get("completedAt", Instant.class);
            if (assignedAt != null && completedAt != null && !completedAt.isBefore(assignedAt)) {
                procHours.computeIfAbsent(userId, k -> new ArrayList<>())
                    .add(Duration.between(assignedAt, completedAt).toMinutes() / 60.0);
            }
        }

        List<UserWorkloadDto> userRows = new ArrayList<>();
        long overloaded = 0;
        long lowLoad = 0;
        for (UUID uid : userNames.keySet()) {
            long[] c = counts.get(uid);
            String wlStatus = c[2] >= 10 ? "HIGH" : (c[2] <= 1 ? "LOW" : "BALANCED");
            if ("HIGH".equals(wlStatus)) overloaded++;
            if ("LOW".equals(wlStatus)) lowLoad++;
            userRows.add(new UserWorkloadDto(
                uid,
                userNames.get(uid),
                userDepts.getOrDefault(uid, "Unassigned"),
                c[0], c[1], c[2], c[3],
                mean(procHours.getOrDefault(uid, List.of())),
                c[4] > 0 ? safePercent(c[5], c[4]) : 100.0,
                wlStatus
            ));
        }
        userRows.sort(Comparator.comparingLong((UserWorkloadDto u) -> u.pendingCount()).reversed());

        return new WorkloadDistributionResponse(userRows, unassignedTasks, roleQueueTasks, overloaded, lowLoad);
    }

    // -------------------------------------------------------------------------
    // Math & Formatting Helpers
    // -------------------------------------------------------------------------

    private record SlaCounts(long total, long breached, double complianceRate) {
    }

    private SlaCounts summarizeSla(List<Tuple> rows) {
        long completed = 0;
        long within = 0;
        long breached = 0;
        for (Tuple r : rows) {
            if (Boolean.TRUE.equals(r.get("overdue", Boolean.class))) {
                breached++;
            }
            if (r.get("status", SlaStatus.class) == SlaStatus.COMPLETED) {
                completed++;
                if (Boolean.TRUE.equals(r.get("withinSla", Boolean.class))) {
                    within++;
                }
            }
        }
        double rate = completed > 0 ? safePercent(within, completed) : (breached > 0 ? 0.0 : 100.0);
        return new SlaCounts(rows.size(), breached, rate);
    }

    private double avgDurationHours(List<Tuple> pairs) {
        List<Double> hours = new ArrayList<>();
        for (Tuple t : pairs) {
            Instant s = t.get("startTs", Instant.class);
            Instant e = t.get("endTs", Instant.class);
            if (s != null && e != null && !e.isBefore(s)) {
                hours.add(Duration.between(s, e).toMinutes() / 60.0);
            }
        }
        return mean(hours);
    }

    private double avgApprovalHoursFromTuples(List<Tuple> approvals) {
        List<Double> hours = new ArrayList<>();
        for (Tuple t : approvals) {
            Instant s = t.get("assignedAt", Instant.class);
            Instant e = t.get("decidedAt", Instant.class);
            if (s != null && e != null && !e.isBefore(s)) {
                hours.add(Duration.between(s, e).toMinutes() / 60.0);
            }
        }
        return mean(hours);
    }

    private List<LabelCountDto> toLabelCounts(Map<String, Long> map, boolean sortDesc) {
        List<LabelCountDto> list = map.entrySet().stream()
            .map(e -> new LabelCountDto(e.getKey(), e.getValue()))
            .collect(java.util.stream.Collectors.toList());
        if (sortDesc) {
            list.sort(Comparator.comparingLong((LabelCountDto l) -> l.count()).reversed());
        }
        return list;
    }

    private String formatBucket(Instant ts, String groupBy) {
        LocalDate date = ts.atZone(ZoneOffset.UTC).toLocalDate();
        if ("MONTH".equals(groupBy)) {
            return date.format(DateTimeFormatter.ofPattern("yyyy-MM"));
        }
        if ("WEEK".equals(groupBy)) {
            WeekFields wf = WeekFields.ISO;
            int week = date.get(wf.weekOfWeekBasedYear());
            int year = date.get(wf.weekBasedYear());
            return String.format("%d-W%02d", year, week);
        }
        return date.toString();
    }

    private double mean(List<Double> values) {
        if (values == null || values.isEmpty()) {
            return 0.0;
        }
        double sum = 0.0;
        for (double v : values) sum += v;
        return round2(sum / values.size());
    }

    private double median(List<Double> values) {
        if (values == null || values.isEmpty()) {
            return 0.0;
        }
        List<Double> sorted = new ArrayList<>(values);
        Collections.sort(sorted);
        int n = sorted.size();
        double mid = (n % 2 == 0)
            ? (sorted.get(n / 2 - 1) + sorted.get(n / 2)) / 2.0
            : sorted.get(n / 2);
        return round2(mid);
    }

    private double safePercent(long numerator, long denominator) {
        if (denominator <= 0) {
            return 0.0;
        }
        return round2((numerator * 100.0) / denominator);
    }

    private double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
