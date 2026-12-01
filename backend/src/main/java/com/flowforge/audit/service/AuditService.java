package com.flowforge.audit.service;

import com.flowforge.audit.AuditOutcome;
import com.flowforge.audit.dto.AuditIntegrityReport;
import com.flowforge.audit.dto.AuditLogResponse;
import com.flowforge.audit.dto.AuditStatisticsResponse;
import com.flowforge.audit.entity.AuditLog;
import com.flowforge.audit.repository.AuditLogRepository;
import com.flowforge.common.event.FlowForgeAuditEvent;
import com.flowforge.common.exception.ResourceNotFoundException;
import com.flowforge.common.util.NullSafe;
import jakarta.persistence.criteria.Predicate;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.io.IOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuditService {

    private static final Pattern SENSITIVE_KV_PATTERN = Pattern.compile(
        "(?i)(\"?(?:password|passwordHash|jwt|token|accessToken|refreshToken|secret|apiKey|authorization|credential)\"?\\s*[:=]\\s*)(\"[^\"]*\"|[^,}\\s]+)"
    );

    private final AuditLogRepository auditLogRepository;
    private final ConcurrentHashMap<UUID, Object> orgChainLocks = new ConcurrentHashMap<>();

    @Transactional
    public AuditLog record(FlowForgeAuditEvent event) {
        return persistAudit(event);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public AuditLog recordStandalone(FlowForgeAuditEvent event) {
        return persistAudit(event);
    }

    private AuditLog persistAudit(FlowForgeAuditEvent event) {
        if (event == null || event.getOrganizationId() == null) {
            return null;
        }
        UUID orgId = event.getOrganizationId();
        Object lock = orgChainLocks.computeIfAbsent(orgId, k -> new Object());
        synchronized (lock) {
            AuditLog previous = auditLogRepository
                .findTopByOrganizationIdOrderBySequenceNumberDesc(orgId)
                .orElse(null);

            long nextSeq = previous == null ? 1L : previous.getSequenceNumber() + 1L;
            String prevHash = previous == null ? "GENESIS" : previous.getRecordHash();
            Instant createdAt = Instant.now();

            String action = normalizeRequired(event.getAction(), "UNKNOWN_ACTION", 80);
            String entityType = normalizeRequired(event.getEntityType(), "SYSTEM", 60);
            AuditOutcome outcome = event.getOutcome() != null ? event.getOutcome() : AuditOutcome.SUCCESS;

            String ip = event.getIpAddress();
            String correlationId = event.getCorrelationId();
            if (ip == null || correlationId == null) {
                HttpServletRequest req = currentRequest();
                if (req != null) {
                    if (ip == null) {
                        ip = resolveClientIp(req);
                    }
                    if (correlationId == null) {
                        correlationId = req.getHeader("X-Correlation-Id");
                        if (correlationId == null || correlationId.isBlank()) {
                            correlationId = req.getHeader("X-Request-Id");
                        }
                    }
                }
            }

            String prevState = sanitizeSensitiveText(event.getPreviousState());
            String newState = sanitizeSensitiveText(event.getNewState());
            String metadata = sanitizeSensitiveText(event.getMetadata());

            AuditLog entry = new AuditLog();
            entry.setId(UUID.randomUUID());
            entry.setOrganizationId(orgId);
            entry.setActorUserId(event.getActorUserId());
            entry.setActorName(truncate(event.getActorName(), 150));
            entry.setActorRole(truncate(event.getActorRole(), 100));
            entry.setDepartmentId(event.getDepartmentId());
            entry.setDepartmentName(truncate(event.getDepartmentName(), 120));
            entry.setAction(action);
            entry.setEntityType(entityType);
            entry.setEntityId(truncate(event.getEntityId(), 80));
            entry.setEntityDisplay(truncate(event.getEntityDisplay(), 200));
            entry.setOutcome(outcome);
            entry.setReason(truncate(sanitizeSensitiveText(event.getReason()), 1000));
            entry.setIpAddress(truncate(ip, 64));
            entry.setCorrelationId(truncate(correlationId, 64));
            entry.setPreviousState(prevState);
            entry.setNewState(newState);
            entry.setMetadata(metadata);
            entry.setSequenceNumber(nextSeq);
            entry.setPreviousHash(prevHash);
            entry.setCreatedAt(createdAt);
            entry.setRecordHash(computeHash(entry));

            return auditLogRepository.save(entry);
        }
    }

    @Transactional(readOnly = true)
    public Page<AuditLogResponse> searchAuditLogs(
        UUID organizationId,
        UUID actorUserId,
        String action,
        String entityType,
        UUID departmentId,
        AuditOutcome outcome,
        Instant from,
        Instant to,
        String search,
        Pageable pageable
    ) {
        Specification<AuditLog> spec = buildSpec(
            organizationId, actorUserId, action, entityType, departmentId, outcome, from, to, search
        );
        return auditLogRepository.findAll(spec, NullSafe.pageable(pageable)).map(AuditLogResponse::from);
    }

    @Transactional(readOnly = true)
    public AuditLogResponse getAuditLog(UUID id, UUID organizationId) {
        AuditLog logEntry = auditLogRepository
            .findByIdAndOrganizationId(NullSafe.uuid(id), NullSafe.uuid(organizationId))
            .orElseThrow(() -> new ResourceNotFoundException("Audit log entry not found"));
        return AuditLogResponse.from(logEntry);
    }

    @Transactional(readOnly = true)
    public AuditStatisticsResponse getStatistics(UUID organizationId) {
        UUID orgId = NullSafe.uuid(organizationId);
        Instant startOfDay = LocalDate.now(ZoneOffset.UTC).atStartOfDay().toInstant(ZoneOffset.UTC);

        long total = auditLogRepository.countByOrganizationId(orgId);
        long today = auditLogRepository.countByOrganizationIdAndCreatedAtAfter(orgId, startOfDay);
        long failed = auditLogRepository.countByOrganizationIdAndOutcome(orgId, AuditOutcome.FAILURE);
        long denied = auditLogRepository.countByOrganizationIdAndOutcome(orgId, AuditOutcome.DENIED);
        List<AuditLogResponse> recent = auditLogRepository.findTop10ByOrganizationIdOrderByCreatedAtDesc(orgId)
            .stream()
            .map(AuditLogResponse::from)
            .toList();

        return new AuditStatisticsResponse(total, today, failed, denied, recent);
    }

    @Transactional(readOnly = true)
    public AuditIntegrityReport verifyChain(UUID organizationId) {
        UUID orgId = NullSafe.uuid(organizationId);
        List<AuditLog> entries = auditLogRepository.findByOrganizationIdOrderBySequenceNumberAsc(orgId);
        String expectedPrevHash = "GENESIS";
        long expectedSeq = 1L;
        for (AuditLog entry : entries) {
            if (entry.getSequenceNumber() != expectedSeq) {
                return new AuditIntegrityReport(
                    orgId,
                    entries.size(),
                    false,
                    entry.getSequenceNumber(),
                    "Sequence gap detected at sequence " + entry.getSequenceNumber()
                );
            }
            if (!expectedPrevHash.equals(entry.getPreviousHash())) {
                return new AuditIntegrityReport(
                    orgId,
                    entries.size(),
                    false,
                    entry.getSequenceNumber(),
                    "Previous hash mismatch at sequence " + entry.getSequenceNumber()
                );
            }
            String recomputed = computeHash(entry);
            if (!recomputed.equals(entry.getRecordHash())) {
                return new AuditIntegrityReport(
                    orgId,
                    entries.size(),
                    false,
                    entry.getSequenceNumber(),
                    "Record hash mismatch at sequence " + entry.getSequenceNumber()
                );
            }
            expectedPrevHash = entry.getRecordHash();
            expectedSeq++;
        }
        return new AuditIntegrityReport(
            orgId,
            entries.size(),
            true,
            null,
            "Audit hash chain verified (" + entries.size() + " records)"
        );
    }

    @Transactional(readOnly = true)
    public void streamCsvExport(
        Writer writer,
        UUID organizationId,
        UUID actorUserId,
        String action,
        String entityType,
        UUID departmentId,
        AuditOutcome outcome,
        Instant from,
        Instant to,
        String search
    ) throws IOException {
        writer.write("Timestamp,Actor,Actor Role,Action,Entity Type,Entity ID,Entity Display,Outcome,Department,Reason\n");
        Specification<AuditLog> spec = buildSpec(
            organizationId, actorUserId, action, entityType, departmentId, outcome, from, to, search
        );
        int pageNum = 0;
        Page<AuditLog> page;
        do {
            Pageable pageable = PageRequest.of(pageNum, 200, Sort.by(Sort.Direction.DESC, "createdAt"));
            page = auditLogRepository.findAll(spec, pageable);
            for (AuditLog entry : page.getContent()) {
                writer.write(String.join(",",
                    csvCell(entry.getCreatedAt() != null ? entry.getCreatedAt().toString() : ""),
                    csvCell(entry.getActorName() != null ? entry.getActorName() : "SYSTEM"),
                    csvCell(entry.getActorRole()),
                    csvCell(entry.getAction()),
                    csvCell(entry.getEntityType()),
                    csvCell(entry.getEntityId()),
                    csvCell(entry.getEntityDisplay()),
                    csvCell(entry.getOutcome() != null ? entry.getOutcome().name() : ""),
                    csvCell(entry.getDepartmentName()),
                    csvCell(entry.getReason())
                ));
                writer.write("\n");
            }
            writer.flush();
            pageNum++;
        } while (page.hasNext());
    }

    /**
     * Neutralizes CSV formula injection (=, +, -, @, tab, CR) and quotes RFC 4180 cells.
     */
    public static String csvCell(String raw) {
        if (raw == null) {
            return "\"\"";
        }
        String sanitized = sanitizeSensitiveText(raw);
        if (!sanitized.isEmpty()) {
            char first = sanitized.charAt(0);
            if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r') {
                sanitized = "'" + sanitized;
            }
        }
        String escaped = sanitized.replace("\"", "\"\"");
        return "\"" + escaped + "\"";
    }

    public static String sanitizeSensitiveText(String raw) {
        if (raw == null) {
            return null;
        }
        return SENSITIVE_KV_PATTERN.matcher(raw).replaceAll("$1\"[REDACTED]\"");
    }

    private Specification<AuditLog> buildSpec(
        UUID organizationId,
        UUID actorUserId,
        String action,
        String entityType,
        UUID departmentId,
        AuditOutcome outcome,
        Instant from,
        Instant to,
        String search
    ) {
        UUID orgId = NullSafe.uuid(organizationId);
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("organizationId"), orgId));
            if (actorUserId != null) {
                predicates.add(cb.equal(root.get("actorUserId"), actorUserId));
            }
            if (action != null && !action.isBlank()) {
                predicates.add(cb.equal(cb.upper(root.get("action")), action.trim().toUpperCase(Locale.ROOT)));
            }
            if (entityType != null && !entityType.isBlank()) {
                predicates.add(cb.equal(cb.upper(root.get("entityType")), entityType.trim().toUpperCase(Locale.ROOT)));
            }
            if (departmentId != null) {
                predicates.add(cb.equal(root.get("departmentId"), departmentId));
            }
            if (outcome != null) {
                predicates.add(cb.equal(root.get("outcome"), outcome));
            }
            if (from != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), from));
            }
            if (to != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("createdAt"), to));
            }
            if (search != null && !search.isBlank()) {
                String pattern = "%" + search.trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.or(
                    cb.like(cb.lower(root.get("actorName")), pattern),
                    cb.like(cb.lower(root.get("action")), pattern),
                    cb.like(cb.lower(root.get("entityType")), pattern),
                    cb.like(cb.lower(root.get("entityDisplay")), pattern),
                    cb.like(cb.lower(root.get("reason")), pattern)
                ));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    private String computeHash(AuditLog entry) {
        String payload = String.join("|",
            String.valueOf(entry.getOrganizationId()),
            String.valueOf(entry.getSequenceNumber()),
            nonNull(entry.getPreviousHash()),
            nonNull(entry.getActorUserId()),
            nonNull(entry.getAction()),
            nonNull(entry.getEntityType()),
            nonNull(entry.getEntityId()),
            entry.getOutcome() != null ? entry.getOutcome().name() : "",
            entry.getCreatedAt() != null ? entry.getCreatedAt().toString() : "",
            nonNull(entry.getPreviousState()),
            nonNull(entry.getNewState())
        );
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashBytes = digest.digest(payload.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashBytes);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    private HttpServletRequest currentRequest() {
        var attrs = RequestContextHolder.getRequestAttributes();
        if (attrs instanceof ServletRequestAttributes servletAttrs) {
            return servletAttrs.getRequest();
        }
        return null;
    }

    private String resolveClientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }

    private String nonNull(Object value) {
        return value == null ? "" : value.toString();
    }

    private String normalizeRequired(String value, String fallback, int maxLen) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        String trimmed = value.trim();
        return trimmed.length() <= maxLen ? trimmed : trimmed.substring(0, maxLen);
    }

    private String truncate(String value, int maxLen) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLen ? value : value.substring(0, maxLen);
    }
}
