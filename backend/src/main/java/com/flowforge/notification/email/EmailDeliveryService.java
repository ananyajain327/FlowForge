package com.flowforge.notification.email;

import com.flowforge.common.exception.ResourceNotFoundException;
import com.flowforge.common.util.NullSafe;
import com.flowforge.notification.EmailDeliveryStatus;
import com.flowforge.notification.dto.EmailDeliveryJobResponse;
import com.flowforge.notification.dto.EmailDeliverySummaryResponse;
import com.flowforge.notification.entity.EmailDeliveryJob;
import com.flowforge.notification.repository.EmailDeliveryJobRepository;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class EmailDeliveryService {

    private final EmailDeliveryJobRepository jobRepository;
    private final EmailDeliveryJobStore jobStore;
    private final MailProperties mailProperties;
    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final Clock clock;

    @Transactional
    public EmailDeliveryJob enqueueEmail(
        UUID organizationId,
        UUID recipientUserId,
        String recipientEmail,
        String templateName,
        String subject,
        String bodyHtml,
        String bodyText,
        String dedupKey
    ) {
        if (recipientEmail == null || recipientEmail.isBlank()
            || recipientEmail.contains("\r") || recipientEmail.contains("\n")) {
            return null;
        }
        String safeSubject = subject == null ? "" : subject.replaceAll("[\\r\\n]+", " ").trim();
        String normalizedDedupKey = dedupKey == null || dedupKey.isBlank()
            ? null
            : truncate(dedupKey.trim(), 160);

        Instant now = Instant.now(clock);
        EmailDeliveryJob job = new EmailDeliveryJob();
        job.setId(UUID.randomUUID());
        job.setOrganizationId(organizationId);
        job.setRecipientUserId(recipientUserId);
        job.setRecipientEmail(recipientEmail.trim().toLowerCase(Locale.ROOT));
        job.setTemplateName(templateName == null || templateName.isBlank() ? "GENERIC_NOTIFICATION" : templateName);
        job.setSubject(truncate(safeSubject, 255));
        job.setBodyHtml(bodyHtml);
        job.setBodyText(bodyText);
        job.setStatus(EmailDeliveryStatus.PENDING);
        job.setRetryCount(0);
        job.setMaxRetries(Math.max(1, mailProperties.getMaxRetries()));
        job.setDedupKey(normalizedDedupKey);
        job.setCreatedAt(now);
        job.setUpdatedAt(now);

        int inserted = jobRepository.insertIfAbsent(
            job.getId().toString(),
            organizationId == null ? null : organizationId.toString(),
            recipientUserId == null ? null : recipientUserId.toString(),
            job.getRecipientEmail(),
            job.getTemplateName(),
            job.getSubject(),
            bodyHtml,
            bodyText,
            job.getMaxRetries(),
            normalizedDedupKey,
            Timestamp.from(now)
        );
        if (inserted == 0 || !jobRepository.existsById(job.getId())) {
            log.debug("Skipping duplicate email job for organization={} dedupKey={}",
                organizationId, normalizedDedupKey);
            return null;
        }
        return job;
    }

    public int processPendingJobs() {
        if (!mailProperties.isEnabled()) {
            log.debug("Email delivery is disabled (flowforge.mail.enabled=false); leaving queued jobs untouched.");
            return 0;
        }

        JavaMailSender sender = mailSenderProvider.getIfAvailable();
        if (sender == null) {
            log.warn("JavaMailSender bean is unavailable despite flowforge.mail.enabled=true.");
            return 0;
        }

        jobStore.recoverStaleJobs();
        String claimToken = UUID.randomUUID().toString();
        List<EmailDeliveryJob> claimedJobs = jobStore.claimDueJobs(claimToken);
        for (EmailDeliveryJob job : claimedJobs) {
            deliverClaimedJob(job, claimToken, sender);
        }
        return claimedJobs.size();
    }

    public EmailDeliveryJobResponse retryJob(UUID jobId, UUID organizationId) {
        UUID id = NullSafe.uuid(jobId);
        UUID orgId = NullSafe.uuid(organizationId);
        EmailDeliveryJob job = jobRepository.findByIdAndOrganizationId(id, orgId)
            .orElseThrow(() -> new ResourceNotFoundException("Email delivery job not found"));

        if (job.getStatus() == EmailDeliveryStatus.SENT) {
            return EmailDeliveryJobResponse.from(job);
        }

        JavaMailSender sender = mailProperties.isEnabled() ? mailSenderProvider.getIfAvailable() : null;
        if (sender == null) {
            EmailDeliveryJob requeued = jobStore.requeueForRetry(id, orgId).orElseThrow(
                () -> new ResourceNotFoundException("Email delivery job not found")
            );
            return EmailDeliveryJobResponse.from(requeued);
        }

        String claimToken = UUID.randomUUID().toString();
        Optional<EmailDeliveryJob> claimed = jobStore.claimForRetry(id, orgId, claimToken);
        if (claimed.isEmpty()) {
            EmailDeliveryJob current = jobRepository.findByIdAndOrganizationId(id, orgId).orElseThrow(
                () -> new ResourceNotFoundException("Email delivery job not found")
            );
            return EmailDeliveryJobResponse.from(current);
        }

        deliverClaimedJob(claimed.get(), claimToken, sender);
        EmailDeliveryJob latest = jobRepository.findByIdAndOrganizationId(id, orgId)
            .orElse(claimed.get());
        return EmailDeliveryJobResponse.from(latest);
    }

    @Transactional(readOnly = true)
    public EmailDeliverySummaryResponse getStatusSummary(UUID organizationId) {
        UUID orgId = NullSafe.uuid(organizationId);
        return new EmailDeliverySummaryResponse(
            mailProperties.isEnabled(),
            jobRepository.countByOrganizationIdAndStatus(orgId, EmailDeliveryStatus.PENDING),
            jobRepository.countByOrganizationIdAndStatus(orgId, EmailDeliveryStatus.PROCESSING),
            jobRepository.countByOrganizationIdAndStatus(orgId, EmailDeliveryStatus.RETRYING),
            jobRepository.countByOrganizationIdAndStatus(orgId, EmailDeliveryStatus.SENT),
            jobRepository.countByOrganizationIdAndStatus(orgId, EmailDeliveryStatus.FAILED)
        );
    }

    @Transactional(readOnly = true)
    public Page<EmailDeliveryJobResponse> getFailedJobs(UUID organizationId, Pageable pageable) {
        return jobRepository.findByOrganizationIdAndStatusOrderByCreatedAtDesc(
                NullSafe.uuid(organizationId),
                EmailDeliveryStatus.FAILED,
                NullSafe.pageable(pageable)
            )
            .map(EmailDeliveryJobResponse::from);
    }

    private void deliverClaimedJob(EmailDeliveryJob job, String claimToken, JavaMailSender sender) {
        try {
            MimeMessage mimeMessage = sender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(
                mimeMessage,
                MimeMessageHelper.MULTIPART_MODE_MIXED_RELATED,
                StandardCharsets.UTF_8.name()
            );
            String recipient = NullSafe.text(job.getRecipientEmail()).replaceAll("[\\r\\n]", "").trim();
            String safeSubj = NullSafe.text(job.getSubject()).replaceAll("[\\r\\n]+", " ").trim();
            helper.setFrom(NullSafe.text(mailProperties.getFrom()));
            helper.setTo(recipient);
            helper.setSubject(safeSubj);
            String plain = job.getBodyText() != null ? job.getBodyText() : "";
            String html = job.getBodyHtml() != null ? job.getBodyHtml() : plain;
            helper.setText(plain, html);

            sender.send(mimeMessage);
        } catch (Exception ex) {
            recordFailure(job, claimToken, ex);
            return;
        }

        try {
            if (!jobStore.markSent(job.getId(), claimToken, Instant.now(clock))) {
                log.warn("Email job {} was sent but its PROCESSING lease no longer matched; "
                    + "another recovery/retry may have taken ownership.", job.getId());
            }
        } catch (Exception ex) {
            log.error("Email job {} was sent but database finalization failed; it remains PROCESSING "
                + "until stale-claim recovery. A retry can duplicate delivery.", job.getId(), ex);
        }
    }

    private void recordFailure(EmailDeliveryJob job, String claimToken, Exception ex) {
        int nextRetryCount = job.getRetryCount() + 1;
        String lastError = truncate(ex.getClass().getSimpleName() + ": " + ex.getMessage(), 1000);
        Instant now = Instant.now(clock);

        int maxRetries = Math.max(1, job.getMaxRetries());
        boolean permanent = nextRetryCount >= maxRetries;
        EmailDeliveryStatus status = permanent ? EmailDeliveryStatus.FAILED : EmailDeliveryStatus.RETRYING;
        Instant nextRetryAt = null;
        if (!permanent) {
            long delaySeconds = Math.max(0L, mailProperties.getRetryDelaySeconds()) * nextRetryCount;
            // Truncate zero-delay retries to whole seconds so H2/MySQL TIMESTAMP rounding never pushes nextRetryAt into the future.
            nextRetryAt = delaySeconds == 0L ? now.truncatedTo(ChronoUnit.SECONDS) : now.plusSeconds(delaySeconds);
            log.warn("Email delivery failed (attempt {}/{}), scheduled retry at {} for job={}",
                nextRetryCount, job.getMaxRetries(), nextRetryAt, job.getId());
        } else {
            log.error("Email delivery permanently failed after {} attempts for job={} ({})",
                nextRetryCount, job.getId(), lastError);
        }

        try {
            boolean updated = jobStore.markFailure(
                job.getId(),
                claimToken,
                nextRetryCount,
                status,
                lastError,
                nextRetryAt
            );
            if (!updated) {
                log.warn("Email job {} failure could not be recorded because its PROCESSING lease "
                    + "no longer matched.", job.getId());
            }
        } catch (Exception dbEx) {
            log.error("Email job {} failed to send and its failure state could not be persisted; "
                + "it remains PROCESSING until stale-claim recovery.", job.getId(), dbEx);
        }
    }

    private String truncate(String value, int maxLen) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLen ? value : value.substring(0, maxLen);
    }
}
