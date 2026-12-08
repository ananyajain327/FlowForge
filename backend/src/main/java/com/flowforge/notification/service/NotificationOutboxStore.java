package com.flowforge.notification.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.flowforge.common.event.FlowForgeNotificationEvent;
import com.flowforge.common.util.NullSafe;
import com.flowforge.notification.NotificationOutboxProperties;
import com.flowforge.notification.dto.NotificationOutboxPayload;
import com.flowforge.notification.entity.NotificationOutboxEvent;
import com.flowforge.notification.repository.NotificationOutboxEventRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class NotificationOutboxStore {

    private final NotificationOutboxEventRepository outboxRepository;
    private final NotificationOutboxProperties properties;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    @Transactional
    public void enqueue(FlowForgeNotificationEvent event) {
        if (event == null || event.getOrganizationId() == null) {
            return;
        }
        NotificationOutboxPayload payload = toPayload(event);
        String eventKey = buildEventKey(payload);
        Instant now = Instant.now(clock);

        outboxRepository.insertIfAbsent(
            UUID.randomUUID().toString(),
            payload.organizationId().toString(),
            payload.recipientUserId() != null ? payload.recipientUserId().toString() : null,
            payload.type() != null ? payload.type().name() : "SYSTEM_ALERT",
            NotificationOutboxPayload.EVENT_TYPE_NOTIFICATION_REQUESTED,
            payload.payloadVersion(),
            writePayload(payload),
            eventKey,
            truncate(payload.dedupKey(), 160),
            Math.max(1, properties.getMaxRetries()),
            Timestamp.from(now)
        );
    }

    public NotificationOutboxPayload toPayload(FlowForgeNotificationEvent event) {
        return new NotificationOutboxPayload(
            NotificationOutboxPayload.VERSION_1,
            NotificationOutboxPayload.EVENT_TYPE_NOTIFICATION_REQUESTED,
            NullSafe.uuid(event.getOrganizationId()),
            event.getRecipientUserId(),
            event.getRecipientEmail(),
            event.getRecipientName(),
            event.getType(),
            event.getPriority(),
            event.getTitle(),
            event.getMessage(),
            event.getRelatedRequestId(),
            event.getRelatedTaskId(),
            event.getRelatedWorkflowId(),
            event.getActionUrl(),
            event.getDedupKey(),
            event.getMetadataSummary(),
            event.getEmailTemplate(),
            event.getEmailSubject(),
            event.isCritical(),
            event.isSendEmail()
        );
    }

    public FlowForgeNotificationEvent toEvent(NotificationOutboxPayload payload) {
        return FlowForgeNotificationEvent.builder()
            .organizationId(payload.organizationId())
            .recipientUserId(payload.recipientUserId())
            .recipientEmail(payload.recipientEmail())
            .recipientName(payload.recipientName())
            .type(payload.type())
            .priority(payload.priority())
            .title(payload.title())
            .message(payload.message())
            .relatedRequestId(payload.relatedRequestId())
            .relatedTaskId(payload.relatedTaskId())
            .relatedWorkflowId(payload.relatedWorkflowId())
            .actionUrl(payload.actionUrl())
            .dedupKey(payload.dedupKey())
            .metadataSummary(payload.metadataSummary())
            .emailTemplate(payload.emailTemplate())
            .emailSubject(payload.emailSubject())
            .critical(payload.critical())
            .sendEmail(payload.sendEmail())
            .build();
    }

    public String buildEventKey(NotificationOutboxPayload payload) {
        String raw = String.join("|",
            safe(payload.eventType()),
            safe(payload.type() != null ? payload.type().name() : null),
            safe(payload.organizationId()),
            safe(payload.recipientUserId()),
            safe(payload.dedupKey())
        );
        return "noe_" + sha256Hex(raw);
    }

    public String writePayload(NotificationOutboxPayload payload) {
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Failed to serialize notification outbox payload", e);
        }
    }

    public NotificationOutboxPayload readPayload(String json) {
        try {
            return objectMapper.readValue(json, NotificationOutboxPayload.class);
        } catch (Exception e) {
            throw new IllegalArgumentException("Failed to deserialize notification outbox payload", e);
        }
    }

    private String safe(Object value) {
        return value == null ? "" : value.toString();
    }

    private String truncate(String value, int maxLen) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLen ? value : value.substring(0, maxLen);
    }

    private String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
