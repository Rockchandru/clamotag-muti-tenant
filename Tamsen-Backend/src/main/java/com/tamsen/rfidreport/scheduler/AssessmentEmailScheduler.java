package com.tamsen.rfidreport.scheduler;


import com.tamsen.rfidreport.enums.EmailType;
import com.tamsen.rfidreport.model.EmailQueue;
import com.tamsen.rfidreport.service.EmailQueueService;
import com.tamsen.rfidreport.service.FileStorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Assessment Email Scheduler.
 *
 * Runs every 10 minutes (configurable via assessment.email.scheduler.cron).
 * Fetches PENDING / RETRYING queue records and sends them via the existing
 * Tamsen ZeptoMail Emailservices — completely isolated from the RFID report
 * scheduler. No existing code is touched.
 *
 * Template mapping:
 *   REGISTRATION_CONFIRMATION → plain HTML body, no attachments
 *   ASSESSMENT_INVITATION     → link in body, no attachments
 *   PASS_WITH_CERTIFICATE     → body + response PDF + certificate PDF
 *   FAIL_REASSESSMENT         → body + response PDF
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class AssessmentEmailScheduler {

    private final EmailQueueService emailQueueService;
    private final FileStorageService fileStorageService;

    /**
     * We reuse the existing Emailservices bean (ZeptoMail).
     * It is injected by name to remain decoupled from the RFID scheduler.
     */
    private final com.tamsen.rfidreport.service.Emailservices emailServices;

    @Value("${assessment.email.from-name:Assessment System}")
    private String fromName;

    @Value("${assessment.email.scheduler.enabled:true}")
    private boolean schedulerEnabled;

    // ── Scheduled job ─────────────────────────────────────────────────────────

    @Scheduled(cron = "${assessment.email.scheduler.cron:0 */10 * * * ?}")
    public void processEmailQueue() {
        if (!schedulerEnabled) {
            log.debug("[ASSESS_EMAIL_SCHEDULER] Scheduler disabled, skipping.");
            return;
        }

        log.info("[ASSESS_EMAIL_SCHEDULER] Starting email queue processing run");

        List<EmailQueue> eligible = emailQueueService.fetchEligible();
        if (eligible.isEmpty()) {
            log.info("[ASSESS_EMAIL_SCHEDULER] No pending emails found.");
            return;
        }

        log.info("[ASSESS_EMAIL_SCHEDULER] Found {} email(s) to process", eligible.size());
        int sent = 0, failed = 0;

        for (EmailQueue queue : eligible) {
            try {
                // Mark PROCESSING to prevent concurrent double-send
                emailQueueService.markProcessing(queue.getId());

                sendEmail(queue);

                emailQueueService.markSent(queue.getId());
                sent++;
                log.info("[ASSESS_EMAIL_SCHEDULER] Sent queueId={} type={} to={}",
                        queue.getId(), queue.getEmailType(), queue.getEmail());

            } catch (Exception ex) {
                failed++;
                log.error("[ASSESS_EMAIL_SCHEDULER] Failed queueId={} type={} to={}: {}",
                        queue.getId(), queue.getEmailType(), queue.getEmail(), ex.getMessage(), ex);
                emailQueueService.markFailed(queue.getId(), ex.getMessage());
            }
        }

        log.info("[ASSESS_EMAIL_SCHEDULER] Run complete. sent={} failed={}", sent, failed);
    }

    // ── Email dispatch ────────────────────────────────────────────────────────

    private void sendEmail(EmailQueue queue) {
        Map<String, String> payload = emailQueueService.deserializePayload(queue.getPayloadJson());
        String emailType            = queue.getEmailType().name();
        String to                   = queue.getEmail();

        String subject = buildSubject(queue.getEmailType(), payload);
        String body    = buildBody(queue.getEmailType(), payload);

        // Build attachments map
        Map<String, byte[]> attachments = new LinkedHashMap<>();
        if (queue.getAttachmentPaths() != null && !queue.getAttachmentPaths().isBlank()) {
            String[] paths = queue.getAttachmentPaths().split(",");
            for (String path : paths) {
                path = path.trim();
                if (path.isEmpty()) continue;
                try {
                    byte[] bytes    = fileStorageService.read(path);
                    String fileName = path.substring(path.lastIndexOf('/') + 1);
                    attachments.put(fileName, bytes);
                    log.debug("[ASSESS_EMAIL_SCHEDULER] Loaded attachment: {}", fileName);
                } catch (Exception ex) {
                    log.warn("[ASSESS_EMAIL_SCHEDULER] Could not load attachment {}: {}",
                            path, ex.getMessage());
                }
            }
        }

        // Send via existing ZeptoMail service
        emailServices.sendWithAttachments(
                new String[]{to},
                new String[]{},
                subject,
                body,
                attachments
        );
    }

    // ── Subject builder ───────────────────────────────────────────────────────

    private String buildSubject(EmailType type, Map<String, String> p) {
        return switch (type) {
            case REGISTRATION_CONFIRMATION -> "Training Session Registration Confirmation";
            case ASSESSMENT_INVITATION     -> "Assessment Invitation - " + p.getOrDefault("sessionName", "");
            case PASS_WITH_CERTIFICATE     -> "Congratulations! Assessment Passed";
            case FAIL_REASSESSMENT         -> "Assessment Result - Reassessment Required";
        };
    }

    // ── Body builder ──────────────────────────────────────────────────────────

    private String buildBody(EmailType type, Map<String, String> p) {
        String name = p.getOrDefault("studentName", "Student");
        return switch (type) {

            case REGISTRATION_CONFIRMATION -> """
                    <html><body style="font-family:Arial,sans-serif;color:#222;line-height:1.6;">
                    <p>Dear %s,</p>
                    <p>Your registration has been <strong>successfully completed</strong>.</p>
                    <table style="border-collapse:collapse;margin:12px 0;">
                      <tr><td style="padding:4px 12px 4px 0;font-weight:bold;">Session Name</td>
                          <td style="padding:4px 0;">%s</td></tr>
                      <tr><td style="padding:4px 12px 4px 0;font-weight:bold;">Session Date</td>
                          <td style="padding:4px 0;">%s</td></tr>
                      <tr><td style="padding:4px 12px 4px 0;font-weight:bold;">Location</td>
                          <td style="padding:4px 0;">%s</td></tr>
                      <tr><td style="padding:4px 12px 4px 0;font-weight:bold;">Registration ID</td>
                          <td style="padding:4px 0;">%s</td></tr>
                    </table>
                    <p>Thank you.</p>
                    <hr style="border:none;border-top:1px solid #eee;margin:12px 0;"/>
                    <p style="font-size:12px;color:#888;">Assessment Management System</p>
                    </body></html>
                    """.formatted(name,
                    p.getOrDefault("sessionName", ""),
                    p.getOrDefault("sessionDate", ""),
                    p.getOrDefault("location", ""),
                    p.getOrDefault("registrationId", ""));

            case ASSESSMENT_INVITATION -> """
                    <html><body style="font-family:Arial,sans-serif;color:#222;line-height:1.6;">
                    <p>Dear %s,</p>
                    <p>Your assessment is now <strong>available</strong>.</p>
                    <table style="border-collapse:collapse;margin:12px 0;">
                      <tr><td style="padding:4px 12px 4px 0;font-weight:bold;">Session</td>
                          <td>%s</td></tr>
                      <tr><td style="padding:4px 12px 4px 0;font-weight:bold;">Duration</td>
                          <td>%s Minutes</td></tr>
                    </table>
                    <p style="margin:16px 0;">
                      <a href="%s"
                         style="background:#2952a3;color:#fff;padding:10px 24px;
                                border-radius:4px;text-decoration:none;font-weight:bold;">
                        Start Assessment
                      </a>
                    </p>
                    <p><em>Good luck!</em></p>
                    <hr style="border:none;border-top:1px solid #eee;margin:12px 0;"/>
                    <p style="font-size:12px;color:#888;">Assessment Management System</p>
                    </body></html>
                    """.formatted(name,
                    p.getOrDefault("sessionName", ""),
                    p.getOrDefault("duration", ""),
                    p.getOrDefault("assessmentLink", "#"));

            case PASS_WITH_CERTIFICATE -> """
                    <html><body style="font-family:Arial,sans-serif;color:#222;line-height:1.6;">
                    <p>Dear %s,</p>
                    <p style="color:#27ae60;font-size:16px;font-weight:bold;">Congratulations!</p>
                    <p>You have <strong>successfully passed</strong> the assessment.</p>
                    <table style="border-collapse:collapse;margin:12px 0;">
                      <tr><td style="padding:4px 12px 4px 0;font-weight:bold;">Score</td>
                          <td>%s%%</td></tr>
                    </table>
                    <p>Please find your <strong>Certificate</strong> and <strong>Assessment Report</strong>
                       attached to this email.</p>
                    <p>Thank you.</p>
                    <hr style="border:none;border-top:1px solid #eee;margin:12px 0;"/>
                    <p style="font-size:12px;color:#888;">Assessment Management System</p>
                    </body></html>
                    """.formatted(name, p.getOrDefault("score", ""));

            case FAIL_REASSESSMENT -> """
                    <html><body style="font-family:Arial,sans-serif;color:#222;line-height:1.6;">
                    <p>Dear %s,</p>
                    <p>Your assessment has been evaluated.</p>
                    <table style="border-collapse:collapse;margin:12px 0;">
                      <tr><td style="padding:4px 12px 4px 0;font-weight:bold;">Score</td>
                          <td>%s%%</td></tr>
                      <tr><td style="padding:4px 12px 4px 0;font-weight:bold;">Required Score</td>
                          <td>%s%%</td></tr>
                    </table>
                    <p>Unfortunately, you have <strong>not met the passing criteria</strong>.</p>
                    <p>Please attend the upcoming <strong>reassessment session</strong>.</p>
                    <p>Your assessment report is attached.</p>
                    <p>Thank you.</p>
                    <hr style="border:none;border-top:1px solid #eee;margin:12px 0;"/>
                    <p style="font-size:12px;color:#888;">Assessment Management System</p>
                    </body></html>
                    """.formatted(name,
                    p.getOrDefault("score", ""),
                    p.getOrDefault("requiredScore", ""));
        };
    }
}
