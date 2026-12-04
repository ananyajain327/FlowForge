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
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class EmailDeliveryService {

    private final EmailDeliveryJobRepository jobRepository;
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
        if (dedupKey != null && !dedupKey.isBlank() && jobRepository.existsByDedupKey(dedupKey)) {
            log.debug("Skipping duplicate email job for dedupKey={}", dedupKey);
            return null;
        }

        EmailDeliveryJob job = new EmailDeliveryJob();
        job.setOrganizationId(organizationId);
        job.setRecipientUserId(recipientUserId);
        job.setRecipientEmail(recipientEmail.trim().toLowerCase());
        job.setTemplateName(templateName == null || templateName.isBlank() ? "GENERIC_NOTIFICATION" : templateName);
        job.setSubject(truncate(safeSubject, 255));
        job.setBodyHtml(bodyHtml);
        job.setBodyText(bodyText);
        job.setStatus(EmailDeliveryStatus.PENDING);
        job.setRetryCount(0);
        job.setMaxRetries(Math.max(1, mailProperties.getMaxRetries()));
        job.setDedupKey(dedupKey);
        return jobRepository.save(job);
    }

    @Transactional
    public int processPendingJobs() {
        if (!mailProperties.isEnabled()) {
            log.debug("Email delivery is disabled (flowforge.mail.enabled=false); leaving queued jobs as PENDING.");
            return 0;
        }

        JavaMailSender sender = mailSenderProvider.getIfAvailable();
        if (sender == null) {
            log.warn("JavaMailSender bean is unavailable despite flowforge.mail.enabled=true.");
            return 0;
        }

        List<EmailDeliveryJob> dueJobs = jobRepository.findDueJobs(Instant.now(clock), PageRequest.of(0, 25));
        int processed = 0;
        for (EmailDeliveryJob job : dueJobs) {
            deliverJob(job, sender);
            processed++;
        }
        return processed;
    }

    @Transactional
    public EmailDeliveryJobResponse retryJob(UUID jobId, UUID organizationId) {
        EmailDeliveryJob job = jobRepository.findByIdAndOrganizationId(
                NullSafe.uuid(jobId),
                NullSafe.uuid(organizationId)
            )
            .orElseThrow(() -> new ResourceNotFoundException("Email delivery job not found"));

        if (job.getStatus() == EmailDeliveryStatus.SENT) {
            return EmailDeliveryJobResponse.from(job);
        }

        job.setStatus(EmailDeliveryStatus.RETRYING);
        job.setNextRetryAt(Instant.now(clock));
        if (job.getRetryCount() >= job.getMaxRetries()) {
            job.setMaxRetries(job.getRetryCount() + 1);
        }
        EmailDeliveryJob saved = jobRepository.save(job);

        if (mailProperties.isEnabled()) {
            JavaMailSender sender = mailSenderProvider.getIfAvailable();
            if (sender != null) {
                deliverJob(saved, sender);
            }
        }
        return EmailDeliveryJobResponse.from(saved);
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

    private void deliverJob(EmailDeliveryJob job, JavaMailSender sender) {
        job.setStatus(EmailDeliveryStatus.PROCESSING);
        jobRepository.save(job);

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

            job.setStatus(EmailDeliveryStatus.SENT);
            job.setSentAt(Instant.now(clock));
            job.setLastError(null);
            job.setNextRetryAt(null);
            jobRepository.save(job);
        } catch (Exception ex) {
            int nextRetryCount = job.getRetryCount() + 1;
            job.setRetryCount(nextRetryCount);
            job.setLastError(truncate(ex.getClass().getSimpleName() + ": " + ex.getMessage(), 1000));
            if (nextRetryCount >= job.getMaxRetries()) {
                job.setStatus(EmailDeliveryStatus.FAILED);
                job.setNextRetryAt(null);
                log.error("Email delivery permanently failed after {} attempts for job={} ({})",
                    nextRetryCount, job.getId(), job.getLastError());
            } else {
                long delaySeconds = Math.max(0L, mailProperties.getRetryDelaySeconds()) * nextRetryCount;
                job.setStatus(EmailDeliveryStatus.RETRYING);
                job.setNextRetryAt(delaySeconds == 0L ? Instant.now(clock) : Instant.now(clock).plusSeconds(delaySeconds));
                log.warn("Email delivery failed (attempt {}/{}), scheduled retry at {} for job={}",
                    nextRetryCount, job.getMaxRetries(), job.getNextRetryAt(), job.getId());
            }
            jobRepository.save(job);
        }
    }

    private String truncate(String value, int maxLen) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLen ? value : value.substring(0, maxLen);
    }
}
