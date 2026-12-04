package com.flowforge.common.exception;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.Locale;

public final class DataIntegrityViolationClassifier {

    private DataIntegrityViolationClassifier() {}

    public static String constraintName(DataIntegrityViolationException ex) {
        Throwable current = ex;
        while (current != null) {
            if (current instanceof ConstraintViolationException cve) {
                String name = cve.getConstraintName();
                if (name != null && !name.isBlank()) {
                    return name;
                }
            }
            current = current.getCause();
        }
        return null;
    }

    public static boolean isRequestIdempotencyConflict(DataIntegrityViolationException ex) {
        String name = normalize(constraintName(ex));
        if ("UQ_REQUESTS_ORG_IDEMPOTENCY".equals(name) || "UQ_REQUESTS_IDEMPOTENCY".equals(name)) {
            return true;
        }
        // Fallback for drivers that do not expose constraint name: require both request-table and idempotency markers.
        String msg = normalize(rootMessage(ex));
        return msg.contains("UQ_REQUESTS_ORG_IDEMPOTENCY")
            || msg.contains("UQ_REQUESTS_IDEMPOTENCY")
            || (msg.contains("REQUESTS") && msg.contains("IDEMPOTENCY") && (msg.contains("UNIQUE") || msg.contains("DUPLICATE")));
    }

    public static boolean isWorkflowInstanceIdempotencyConflict(DataIntegrityViolationException ex) {
        String name = normalize(constraintName(ex));
        if ("UQ_WI_ORG_IDEMPOTENCY".equals(name) || "UQ_WI_IDEMPOTENCY".equals(name) || "UQ_WI_IDEMPOTENCY_KEY".equals(name)) {
            return true;
        }
        String msg = normalize(rootMessage(ex));
        return msg.contains("UQ_WI_ORG_IDEMPOTENCY")
            || msg.contains("UQ_WI_IDEMPOTENCY")
            || (msg.contains("WORKFLOW_INSTANCES") && msg.contains("IDEMPOTENCY") && (msg.contains("UNIQUE") || msg.contains("DUPLICATE")));
    }

    public static boolean isAnyIdempotencyConflict(DataIntegrityViolationException ex) {
        return isRequestIdempotencyConflict(ex) || isWorkflowInstanceIdempotencyConflict(ex);
    }

    private static String rootMessage(Throwable ex) {
        Throwable current = ex;
        String message = ex.getMessage();
        while (current != null) {
            if (current.getMessage() != null && !current.getMessage().isBlank()) {
                message = current.getMessage();
            }
            current = current.getCause();
        }
        return message == null ? "" : message;
    }

    private static String normalize(String value) {
        return value == null ? "" : value.toUpperCase(Locale.ROOT);
    }
}
