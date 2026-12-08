package com.flowforge.notification.service;

import com.flowforge.common.event.FlowForgeNotificationEvent;
import com.flowforge.common.exception.ResourceNotFoundException;
import com.flowforge.common.util.NullSafe;
import com.flowforge.notification.NotificationDeliveryStatus;
import com.flowforge.notification.NotificationPriority;
import com.flowforge.notification.NotificationType;
import com.flowforge.notification.dto.NotificationResponse;
import com.flowforge.notification.dto.NotificationUnreadCountResponse;
import com.flowforge.notification.email.EmailDeliveryService;
import com.flowforge.notification.email.EmailTemplateService;
import com.flowforge.notification.entity.Notification;
import com.flowforge.notification.entity.NotificationPreference;
import com.flowforge.notification.repository.NotificationRepository;
import com.flowforge.user.User;
import com.flowforge.user.UserRepository;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationService {

    private final NotificationRepository notificationRepository;
    private final NotificationPreferenceService preferenceService;
    private final EmailTemplateService emailTemplateService;
    private final EmailDeliveryService emailDeliveryService;
    private final UserRepository userRepository;
    private final NotificationSseService notificationSseService;

    @Transactional
    public void processNotificationEvent(FlowForgeNotificationEvent event) {
        if (event == null || event.getOrganizationId() == null) {
            return;
        }
        UUID orgId = event.getOrganizationId();
        UUID recipientId = event.getRecipientUserId();

        // Support invitation or external email-only events when recipientUserId is null
        if (recipientId == null) {
            if (event.isSendEmail() && event.getRecipientEmail() != null && !event.getRecipientEmail().isBlank()) {
                enqueueEmailFromEvent(event, event.getRecipientEmail(), event.getRecipientName());
            }
            return;
        }

        NotificationPreference pref = preferenceService.getOrCreateEntity(orgId, recipientId);
        NotificationType type = event.getType() != null ? event.getType() : NotificationType.SYSTEM_ALERT;
        boolean categoryAllowed = preferenceService.isCategoryEnabled(pref, type, event.isCritical());
        if (!categoryAllowed) {
            return;
        }

        boolean createInApp = event.isCritical() || pref.isInAppEnabled();
        if (createInApp) {
            String dedupKey = event.getDedupKey();
            if (dedupKey != null && !dedupKey.isBlank()
                && notificationRepository.existsByOrganizationIdAndRecipientUserIdAndDedupKey(orgId, recipientId, dedupKey)) {
                log.debug("Skipping duplicate in-app notification for user={} dedupKey={}", recipientId, dedupKey);
            } else {
                Notification notification = new Notification();
                notification.setOrganizationId(orgId);
                notification.setRecipientUserId(recipientId);
                notification.setNotificationType(type);
                notification.setTitle(truncate(event.getTitle(), 200));
                notification.setMessage(truncate(event.getMessage(), 1000));
                notification.setRelatedRequestId(event.getRelatedRequestId());
                notification.setRelatedTaskId(event.getRelatedTaskId());
                notification.setRelatedWorkflowId(event.getRelatedWorkflowId());
                notification.setActionUrl(truncate(event.getActionUrl(), 500));
                notification.setPriority(event.getPriority() != null ? event.getPriority() : NotificationPriority.NORMAL);
                notification.setDeliveryStatus(NotificationDeliveryStatus.DELIVERED);
                notification.setDedupKey(truncate(dedupKey, 160));
                notification.setMetadataSummary(truncate(event.getMetadataSummary(), 500));
                Notification saved = notificationRepository.save(notification);
                NotificationResponse ssePayload = NotificationResponse.from(saved);
                if (TransactionSynchronizationManager.isSynchronizationActive()) {
                    TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            notificationSseService.sendNotification(recipientId, ssePayload);
                        }
                    });
                } else {
                    notificationSseService.sendNotification(recipientId, ssePayload);
                }
            }
        }

        boolean shouldSendEmail = event.isSendEmail() && (event.isCritical() || pref.isEmailEnabled());
        if (shouldSendEmail) {
            String targetEmail = event.getRecipientEmail();
            String targetName = event.getRecipientName();
            if ((targetEmail == null || targetEmail.isBlank()) || (targetName == null || targetName.isBlank())) {
                User user = userRepository.findByIdAndOrganizationId(recipientId, orgId).orElse(null);
                if (user != null) {
                    if (targetEmail == null || targetEmail.isBlank()) {
                        targetEmail = user.getEmail();
                    }
                    if (targetName == null || targetName.isBlank()) {
                        targetName = user.getFullName();
                    }
                }
            }
            if (targetEmail != null && !targetEmail.isBlank()) {
                enqueueEmailFromEvent(event, targetEmail, targetName);
            }
        }
    }

    private void enqueueEmailFromEvent(FlowForgeNotificationEvent event, String email, String name) {
        String template = event.getEmailTemplate() != null
            ? event.getEmailTemplate()
            : (event.getType() != null ? event.getType().name() : "GENERIC_NOTIFICATION");
        String subject = event.getEmailSubject() != null && !event.getEmailSubject().isBlank()
            ? event.getEmailSubject()
            : "[FlowForge] " + (event.getTitle() == null ? "Notification" : event.getTitle());

        EmailTemplateService.RenderedEmail rendered = emailTemplateService.render(
            template,
            subject,
            name,
            event.getTitle(),
            event.getMessage(),
            event.getActionUrl(),
            "View in FlowForge"
        );
        String emailDedup = event.getDedupKey() != null ? "email:" + event.getDedupKey() : null;
        emailDeliveryService.enqueueEmail(
            event.getOrganizationId(),
            event.getRecipientUserId(),
            email,
            template,
            rendered.subject(),
            rendered.htmlBody(),
            rendered.textBody(),
            emailDedup
        );
    }

    @Transactional(readOnly = true)
    public Page<NotificationResponse> listNotifications(
        UUID organizationId,
        UUID userId,
        Boolean unreadOnly,
        NotificationType type,
        Instant from,
        Instant to,
        String search,
        Pageable pageable
    ) {
        UUID orgId = NullSafe.uuid(organizationId);
        UUID uid = NullSafe.uuid(userId);
        Specification<Notification> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("organizationId"), orgId));
            predicates.add(cb.equal(root.get("recipientUserId"), uid));
            if (Boolean.TRUE.equals(unreadOnly)) {
                predicates.add(cb.isFalse(root.get("read")));
            } else if (Boolean.FALSE.equals(unreadOnly)) {
                predicates.add(cb.isTrue(root.get("read")));
            }
            if (type != null) {
                predicates.add(cb.equal(root.get("notificationType"), type));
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
                    cb.like(cb.lower(root.get("title")), pattern),
                    cb.like(cb.lower(root.get("message")), pattern)
                ));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
        return notificationRepository.findAll(spec, NullSafe.pageable(pageable))
            .map(NotificationResponse::from);
    }

    @Transactional(readOnly = true)
    public NotificationUnreadCountResponse getUnreadCount(UUID organizationId, UUID userId) {
        long count = notificationRepository.countByOrganizationIdAndRecipientUserIdAndReadFalse(
            NullSafe.uuid(organizationId),
            NullSafe.uuid(userId)
        );
        return new NotificationUnreadCountResponse(count);
    }

    @Transactional(readOnly = true)
    public NotificationResponse getNotification(UUID id, UUID organizationId, UUID userId) {
        Notification notification = notificationRepository
            .findByIdAndOrganizationIdAndRecipientUserId(
                NullSafe.uuid(id),
                NullSafe.uuid(organizationId),
                NullSafe.uuid(userId)
            )
            .orElseThrow(() -> new ResourceNotFoundException("Notification not found"));
        return NotificationResponse.from(notification);
    }

    @Transactional
    public NotificationResponse markRead(UUID id, UUID organizationId, UUID userId) {
        Notification notification = notificationRepository
            .findByIdAndOrganizationIdAndRecipientUserId(
                NullSafe.uuid(id),
                NullSafe.uuid(organizationId),
                NullSafe.uuid(userId)
            )
            .orElseThrow(() -> new ResourceNotFoundException("Notification not found"));
        if (!notification.isRead()) {
            notification.setRead(true);
            notification.setReadAt(Instant.now());
            notification = notificationRepository.save(notification);
        }
        return NotificationResponse.from(notification);
    }

    @Transactional
    public NotificationResponse markUnread(UUID id, UUID organizationId, UUID userId) {
        Notification notification = notificationRepository
            .findByIdAndOrganizationIdAndRecipientUserId(
                NullSafe.uuid(id),
                NullSafe.uuid(organizationId),
                NullSafe.uuid(userId)
            )
            .orElseThrow(() -> new ResourceNotFoundException("Notification not found"));
        if (notification.isRead()) {
            notification.setRead(false);
            notification.setReadAt(null);
            notification = notificationRepository.save(notification);
        }
        return NotificationResponse.from(notification);
    }

    @Transactional
    public int markAllRead(UUID organizationId, UUID userId) {
        return notificationRepository.markAllAsRead(
            NullSafe.uuid(organizationId),
            NullSafe.uuid(userId),
            Instant.now()
        );
    }

    @Transactional
    public void deleteNotification(UUID id, UUID organizationId, UUID userId) {
        Notification notification = notificationRepository
            .findByIdAndOrganizationIdAndRecipientUserId(
                NullSafe.uuid(id),
                NullSafe.uuid(organizationId),
                NullSafe.uuid(userId)
            )
            .orElseThrow(() -> new ResourceNotFoundException("Notification not found"));
        notificationRepository.delete(NullSafe.entity(notification));
    }

    private String truncate(String value, int maxLen) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLen ? value : value.substring(0, maxLen);
    }
}
