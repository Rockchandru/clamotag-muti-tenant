package com.tamsen.rfidreport.service;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tamsen.rfidreport.enums.EmailQueueStatus;
import com.tamsen.rfidreport.enums.EmailType;
import com.tamsen.rfidreport.model.EmailQueue;
import com.tamsen.rfidreport.model.Student;
import com.tamsen.rfidreport.repository.EmailQueueRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * Email Queue Service.
 *
 * NEVER sends email directly. Always creates a queue record.
 * The AssessmentEmailScheduler picks up PENDING records and sends them.
 *
 * This design mirrors the existing Tamsen EmailScheduler pattern:
 *   queue → scheduler → Emailservices (ZeptoMail) → mark SENT / FAILED.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class EmailQueueService {

    private final EmailQueueRepository emailQueueRepository;
    private final ObjectMapper objectMapper;

    /**
     * Enqueue a new email.
     *
     * @param student         recipient
     * @param emailType       what kind of email (drives template selection in scheduler)
     * @param templatePayload key-value data for template substitution
     * @param attachmentPaths list of relative file paths to attach (may be null)
     */
    @Transactional
    public EmailQueue queueEmail(Student student,
                                 EmailType emailType,
                                 Map<String, String> templatePayload,
                                 List<String> attachmentPaths) {
        String payloadJson = serializePayload(templatePayload);
        String attachmentsStr = (attachmentPaths != null && !attachmentPaths.isEmpty())
                ? String.join(",", attachmentPaths)
                : null;

        EmailQueue queue = EmailQueue.builder()
                .student(student)
                .email(student.getEmail())
                .emailType(emailType)
                .status(EmailQueueStatus.PENDING)
                .retryCount(0)
                .maxRetries(3)
                .scheduledTime(LocalDateTime.now())
                .payloadJson(payloadJson)
                .attachmentPaths(attachmentsStr)
                .build();

        queue = emailQueueRepository.save(queue);
        log.info("[EMAIL_QUEUE] Queued emailType={} studentId={} queueId={}",
                emailType, student.getId(), queue.getId());
        return queue;
    }

    /**
     * Mark a queue record as PROCESSING (prevents double-send in concurrent schedulers).
     */
    @Transactional
    public void markProcessing(Long id) {
        emailQueueRepository.updateStatus(id, EmailQueueStatus.PROCESSING);
    }

    /**
     * Mark a queue record as SENT.
     */
    @Transactional
    public void markSent(Long id) {
        emailQueueRepository.findById(id).ifPresent(q -> {
            q.setStatus(EmailQueueStatus.SENT);
            q.setSentTime(LocalDateTime.now());
            emailQueueRepository.save(q);
        });
    }

    /**
     * Mark a queue record as FAILED, increment retry count.
     * If retryCount < maxRetries, status moves to RETRYING; otherwise stays FAILED.
     */
    @Transactional
    public void markFailed(Long id, String errorMessage) {
        emailQueueRepository.findById(id).ifPresent(q -> {
            q.setRetryCount(q.getRetryCount() + 1);
            q.setLastError(errorMessage);
            if (q.getRetryCount() < q.getMaxRetries()) {
                q.setStatus(EmailQueueStatus.RETRYING);
                q.setScheduledTime(LocalDateTime.now().plusMinutes(10L * q.getRetryCount()));
                log.warn("[EMAIL_QUEUE] id={} marked RETRYING attempt={}", id, q.getRetryCount());
            } else {
                q.setStatus(EmailQueueStatus.FAILED);
                log.error("[EMAIL_QUEUE] id={} permanently FAILED after {} retries", id, q.getRetryCount());
            }
            emailQueueRepository.save(q);
        });
    }

    /**
     * Fetch all emails eligible for processing (PENDING + RETRYING within retry limit).
     */
    @Transactional(readOnly = true)
    public List<EmailQueue> fetchEligible() {
        return emailQueueRepository.findEligibleForProcessing();
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private String serializePayload(Map<String, String> payload) {
        if (payload == null) return "{}";
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            log.warn("[EMAIL_QUEUE] Failed to serialize payload: {}", e.getMessage());
            return "{}";
        }
    }

    @SuppressWarnings("unchecked")
    public Map<String, String> deserializePayload(String json) {
        if (json == null || json.isBlank()) return Map.of();
        try {
            return objectMapper.readValue(json, Map.class);
        } catch (JsonProcessingException e) {
            log.warn("[EMAIL_QUEUE] Failed to deserialize payload: {}", e.getMessage());
            return Map.of();
        }
    }
}
