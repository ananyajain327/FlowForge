package com.flowforge.audit.dto;

import java.util.UUID;

public record AuditIntegrityReport(
    UUID organizationId,
    long totalChecked,
    boolean valid,
    Long brokenAtSequence,
    String message
) {
}
