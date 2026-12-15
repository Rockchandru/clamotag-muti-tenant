package com.tamsen.rfidreport.service;
import com.tamsen.rfidreport.enums.AuditAction;
import com.tamsen.rfidreport.enums.EmailType;
import com.tamsen.rfidreport.exception.CertificateGenerationException;
import com.tamsen.rfidreport.model.*;
import com.tamsen.rfidreport.repository.AssessmentAttemptRepository;
import com.tamsen.rfidreport.repository.CertificateRepository;
import com.tamsen.rfidreport.repository.CertificateTemplateRepository;
import com.tamsen.rfidreport.util.CodeGeneratorUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Post-evaluation processor.
 * Runs in a REQUIRES_NEW transaction after the evaluation engine has
 * finished computing and saving the result (but the outer transaction
 * may not be committed yet — this method never re-queries the attempt).
 *
 * FIX (NullPointerException on getPercentage()):
 *   The previous version called attemptRepository.findById(attempt.getId())
 *   at the start of this method. Because REQUIRES_NEW opens a brand-new
 *   transaction with its own DB connection, and the outer transaction in
 *   EvaluationEngine had NOT committed yet, that findById() read STALE data
 *   — the attempt still showed result=IN_PROGRESS, percentage=null.
 *
 *   Fix: use the in-memory `attempt` object passed in directly. It was
 *   already fully populated (percentage, result, passFlag, student,
 *   assessment) by EvaluationEngine immediately before this method was
 *   called, so there is no need — and it is actively wrong — to reload it.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class PostEvaluationService {

    private final PdfGeneratorService           pdfGeneratorService;
    private final FileStorageService             fileStorageService;
    private final CertificateRepository          certificateRepository;
    private final CertificateTemplateRepository  certificateTemplateRepository;
    private final AssessmentAttemptRepository    attemptRepository;
    private final EmailQueueService              emailQueueService;
    private final AssessmentAuditLogService      auditLogService;
    private final CodeGeneratorUtil              codeGeneratorUtil;

    @Transactional
    public void process(AssessmentAttempt attempt) {

        log.info("[POST_EVAL] attemptId={} result={} pass={} percentage={}",
                attempt.getId(), attempt.getResult(), attempt.getPassFlag(),
                attempt.getPercentage());

        Student    student    = attempt.getStudent();
        Assessment assessment = attempt.getAssessment();
        Session    session    = assessment.getSession();

        // ── Step 1: Generate assessment response PDF ──────────────────────────
        String responsePdfPath = null;
        try {
            byte[] pdf     = pdfGeneratorService.generateAssessmentResponsePdf(attempt);
            String pdfName = "response_attempt_" + attempt.getId() + ".pdf";
            responsePdfPath = fileStorageService.storeBytes(
                    pdf, FileStorageService.DIR_REPORTS, pdfName);
            attempt.setResponsePdfPath(responsePdfPath);
           // attemptRepository.save(attempt);       this will comment for like when an save it two time so now comment it . error is lock time out exed
            log.info("[POST_EVAL] Response PDF stored: {}", responsePdfPath);
        } catch (Exception ex) {
            log.error("[POST_EVAL] Response PDF failed for attemptId={}: {}",
                    attempt.getId(), ex.getMessage());
            // Continue — a failed PDF should not block the email queue
        }

        // ── Step 2: Branch on PASS / FAIL ────────────────────────────────────
        if (Boolean.TRUE.equals(attempt.getPassFlag())) {
            processPass(attempt, student, session, responsePdfPath);
        } else {
            processFail(attempt, student, session, assessment, responsePdfPath);
        }

        auditLogService.log(AuditAction.RESULT_GENERATED, "ATTEMPT", attempt.getId(),
                String.format("Result: %s %.2f%% — %s attempt #%d",
                        attempt.getResult(), attempt.getPercentage(),
                        student.getEmail(), attempt.getAttemptNumber()),
                "SYSTEM");
    }

    // ── PASS workflow ─────────────────────────────────────────────────────────

    private void processPass(AssessmentAttempt attempt, Student student,
                             Session session, String responsePdfPath) {
        log.info("[POST_EVAL] PASS workflow studentId={}", student.getId());
        String certPdfPath = null;
        Certificate certificate = null;

        try {
            String certNumber = codeGeneratorUtil.generateCertificateNumber();

            CertificateTemplate template = certificateTemplateRepository
                    .findFirstByIsActiveTrueOrderByCreatedAtDesc().orElse(null);

            Certificate tempCert = Certificate.builder()
                    .certificateNumber(certNumber)
                    .issueDate(LocalDate.now())
                    .attempt(attempt)
                    .filePath("")
                    .build();

            byte[] certPdf = pdfGeneratorService.generateCertificatePdf(
                    attempt, tempCert, template);

            certPdfPath = fileStorageService.storeBytes(
                    certPdf, FileStorageService.DIR_CERTIFICATES, certNumber + ".pdf");

            certificate = Certificate.builder()
                    .attempt(attempt)
                    .certificateNumber(certNumber)
                    .filePath(certPdfPath)
                    .issueDate(LocalDate.now())
                    .build();
            certificate = certificateRepository.save(certificate);

            log.info("[POST_EVAL] Certificate {} saved at {}", certNumber, certPdfPath);

            auditLogService.log(AuditAction.CERTIFICATE_GENERATED, "CERTIFICATE",
                    certificate.getId(),
                    "Certificate " + certNumber + " for " + student.getEmail(), "SYSTEM");

        } catch (Exception ex) {
            log.error("[POST_EVAL] Certificate failed for attemptId={}: {}",
                    attempt.getId(), ex.getMessage(), ex);
            throw new CertificateGenerationException(
                    "Certificate generation failed: " + ex.getMessage(), ex);
        }

        List<String> attachments = new ArrayList<>();
        if (responsePdfPath != null) attachments.add(responsePdfPath);
        if (certPdfPath     != null) attachments.add(certPdfPath);

        emailQueueService.queueEmail(student, EmailType.PASS_WITH_CERTIFICATE,
                Map.of(
                        "studentName", student.getFullName(),
                        "sessionName", session.getSessionName(),
                        "score",       attempt.getPercentage().toPlainString(),
                        "certNumber",  certificate.getCertificateNumber()
                ),
                attachments);
    }

    // ── FAIL workflow ─────────────────────────────────────────────────────────

    private void processFail(AssessmentAttempt attempt, Student student,
                             Session session, Assessment assessment,
                             String responsePdfPath) {
        log.info("[POST_EVAL] FAIL workflow studentId={} attempt#{}",
                student.getId(), attempt.getAttemptNumber());

        List<String> attachments = new ArrayList<>();
        if (responsePdfPath != null) attachments.add(responsePdfPath);

        emailQueueService.queueEmail(student, EmailType.FAIL_REASSESSMENT,
                Map.of(
                        "studentName",   student.getFullName(),
                        "sessionName",   session.getSessionName(),
                        "score",         attempt.getPercentage().toPlainString(),
                        "requiredScore", assessment.getPassPercentage().toPlainString()
                ),
                attachments);
    }
}
