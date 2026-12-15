package com.tamsen.rfidreport.service;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tamsen.rfidreport.dto.CreateAssessmentRequest;
import com.tamsen.rfidreport.dto.QuestionRequest;
import com.tamsen.rfidreport.enums.*;
import com.tamsen.rfidreport.exception.AssessmentNotFoundException;
import com.tamsen.rfidreport.exception.SessionNotFoundException;
import com.tamsen.rfidreport.model.*;
import com.tamsen.rfidreport.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class AssessmentService {

    private final AssessmentRepository assessmentRepository;
    private final SessionRepository sessionRepository;
    private final QuestionRepository questionRepository;
    private final AttendanceRepository attendanceRepository;
    private final RegistrationRepository registrationRepository;
    private final AssessmentAttemptRepository attemptRepository;
    private final StudentRepository studentRepository;
    private final AttendanceService attendanceService;
    private final AssessmentAuditLogService auditLogService;
    private final EmailQueueService emailQueueService;
    private final VersioningService versioningService;
    private final RecurringDeliveryScheduleService recurringScheduleService;
    private final ObjectMapper objectMapper;

    @Value("${assessment.base-url:http://localhost:5173/}")
    private String baseUrl;

    // ═══════════════════════════════════════════════════════════════

    @Transactional
    public Assessment createAssessment(CreateAssessmentRequest req) {
        Session session = sessionRepository.findById(req.getSessionId())
                .orElseThrow(() -> new SessionNotFoundException(req.getSessionId()));

        if (assessmentRepository.existsBySessionIdAndIsCurrentVersionTrue(req.getSessionId())) {
            throw new IllegalArgumentException("An assessment already exists for this session.");
        }

        Assessment assessment = Assessment.builder()
                .session(session)
                .title(req.getTitle())
                .totalQuestions(0)
                .questionsToDisplay(req.getQuestionsToDisplay())
                .totalMarks(req.getTotalMarks())
                .passPercentage(req.getPassPercentage())
                .durationMinutes(req.getDurationMinutes())
                .assessmentStatus(AssessmentStatus.DRAFT)
                .questionsLocked(false)
                .version(1)
                .isCurrentVersion(true)
                .effectiveFrom(LocalDateTime.now())
                .previousVersionId(null)
                .createdBy(req.getCreatedBy())
                .build();

        assessment = assessmentRepository.save(assessment);

        if (req.getQuestions() != null && !req.getQuestions().isEmpty()) {
            int order = 1;
            for (QuestionRequest qr : req.getQuestions()) {
                if (qr.getDisplayOrder() == null) qr.setDisplayOrder(order++);
                saveQuestion(assessment, qr);
            }
            // FIXED: countByAssessmentId → countByAssessment_Id
            long qCount = questionRepository.countByAssessment_Id(assessment.getId());
            assessment.setTotalQuestions((int) qCount);
            assessment = assessmentRepository.save(assessment);
        }

        log.info("[ASSESSMENT] Created assessmentId={} sessionId={}", assessment.getId(), req.getSessionId());
        auditLogService.log(AuditAction.ASSESSMENT_STARTED, "ASSESSMENT", assessment.getId(),
                "Assessment created: " + req.getTitle(), req.getCreatedBy());
        return assessment;
    }

    // ═══════════════════════════════════════════════════════════════

    @Transactional
    public Question addQuestion(Long assessmentId, QuestionRequest req) {
        Assessment assessment = findById(assessmentId);

        assessment = versioningService.ensureEditableAssessment(assessment);

        // FIXED: countByAssessmentId → countByAssessment_Id
        if (req.getDisplayOrder() == null) {
            long count = questionRepository.countByAssessment_Id(assessment.getId());
            req.setDisplayOrder((int) count + 1);
        }
        Question q = saveQuestion(assessment, req);
        // FIXED: countByAssessmentId → countByAssessment_Id
        long qCount = questionRepository.countByAssessment_Id(assessment.getId());
        assessment.setTotalQuestions((int) qCount);
        assessmentRepository.save(assessment);
        return q;
    }

    @Transactional
    public Question editQuestion(Long assessmentId, Long questionId, QuestionRequest req) {
        Assessment assessment = findById(assessmentId);

        assessment = versioningService.ensureEditableAssessment(assessment);

        Question q = questionRepository.findById(questionId)
                .orElseThrow(() -> new IllegalArgumentException("Question not found: " + questionId));

        if (!q.getAssessment().getId().equals(assessment.getId())) {
            // FIXED: findByAssessmentIdAndDisplayOrder → findByAssessment_IdAndDisplayOrder
            q = questionRepository.findByAssessment_IdAndDisplayOrder(assessment.getId(), q.getDisplayOrder())
                    .orElseThrow(() -> new IllegalArgumentException("Question not found in current version: " + questionId));
        }

        applyQuestionFields(q, req);
        return questionRepository.save(q);
    }

    @Transactional
    public void deleteQuestion(Long assessmentId, Long questionId) {
        Assessment assessment = findById(assessmentId);

        assessment = versioningService.ensureEditableAssessment(assessment);

        Question q = questionRepository.findById(questionId)
                .orElseThrow(() -> new IllegalArgumentException("Question not found: " + questionId));

        if (!q.getAssessment().getId().equals(assessment.getId())) {
            // FIXED: findByAssessmentIdAndDisplayOrder → findByAssessment_IdAndDisplayOrder
            q = questionRepository.findByAssessment_IdAndDisplayOrder(assessment.getId(), q.getDisplayOrder())
                    .orElseThrow(() -> new IllegalArgumentException("Question not found in current version: " + questionId));
        }

        questionRepository.deleteById(q.getId());
        // FIXED: countByAssessmentId → countByAssessment_Id
        long qCount = questionRepository.countByAssessment_Id(assessment.getId());
        assessment.setTotalQuestions((int) qCount);
        assessmentRepository.save(assessment);
    }

    // ═══════════════════════════════════════════════════════════════

    @Transactional
    public Assessment activateAssessment(Long assessmentId, String activatedBy) {
        Assessment assessment = findById(assessmentId);

        if (assessment.getAssessmentStatus() != AssessmentStatus.DRAFT) {
            throw new IllegalArgumentException("Only DRAFT assessments can be activated.");
        }

        // FIXED: countByAssessmentId → countByAssessment_Id
        long qCount = questionRepository.countByAssessment_Id(assessmentId);
        if (qCount == 0) {
            throw new IllegalArgumentException("Assessment has no questions.");
        }

        Long sessionId = assessment.getSession().getId();

        long unmarked = attendanceService.countUnmarkedAttendance(sessionId);
        if (unmarked > 0) {
            throw new IllegalArgumentException(
                    "Attendance must be marked for all students before activating. " +
                            unmarked + " student(s) have unmarked attendance.");
        }

        assessment.setQuestionsLocked(true);
        assessment.setSecureToken(UUID.randomUUID().toString().replace("-", ""));
        assessment.setAssessmentStatus(AssessmentStatus.ACTIVE);
        assessment.setActivatedAt(LocalDateTime.now());
        assessment = assessmentRepository.save(assessment);

        log.info("[ASSESSMENT] Activated assessmentId={}", assessmentId);
        distributeLinks(assessment, sessionId);

        recurringScheduleService.createSchedulesForAllRegisteredStudents(sessionId);

        auditLogService.log(AuditAction.ASSESSMENT_STARTED, "ASSESSMENT", assessmentId,
                "Assessment activated by " + activatedBy, activatedBy);
        return assessment;
    }

    // ═══════════════════════════════════════════════════════════════

    @Transactional
    public int createReassessmentAttempts(Long assessmentId, String activatedBy) {
        Assessment assessment = findById(assessmentId);

        if (assessment.getAssessmentStatus() != AssessmentStatus.ACTIVE) {
            throw new IllegalArgumentException("Only ACTIVE assessments can have re-assessment attempts created.");
        }

        Long sessionId = assessment.getSession().getId();
        List<Registration> registrations = registrationRepository.findBySessionId(sessionId);

        int count = 0;
        for (Registration reg : registrations) {
            Student student = reg.getStudent();

            boolean hasPassed = attemptRepository.existsByStudentIdAndAssessmentIdAndResult(
                    student.getId(), assessmentId, AttemptResult.PASS);
            if (hasPassed) continue;

            boolean hasFailed = attemptRepository.existsByStudentIdAndAssessmentIdAndResult(
                    student.getId(), assessmentId, AttemptResult.FAIL);
            if (!hasFailed) continue;

            if (!attendanceService.isEligibleForAssessment(student.getId(), sessionId)) continue;

            int nextAttempt = attemptRepository.findMaxAttemptNumber(student.getId(), assessmentId) + 1;

            AssessmentAttempt attempt = AssessmentAttempt.builder()
                    .student(student)
                    .assessment(assessment)
                    .attemptNumber(nextAttempt)
                    .build();
            attemptRepository.save(attempt);

            Map<String, String> payload = Map.of(
                    "studentName", student.getFullName(),
                    "sessionName", assessment.getSession().getSessionName(),
                    "duration", assessment.getDurationMinutes().toString(),
                    "assessmentLink", buildLink(assessment, student.getId())
            );
            emailQueueService.queueEmail(student, EmailType.ASSESSMENT_INVITATION, payload, null);
            count++;
        }

        auditLogService.log(AuditAction.REASSESSMENT_CREATED, "ASSESSMENT", assessmentId,
                "Re-assessment created for " + count + " failed students by " + activatedBy, activatedBy);
        return count;
    }

    // ═══════════════════════════════════════════════════════════════

    @Transactional(readOnly = true)
    public Assessment findById(Long id) {
        return assessmentRepository.findById(id)
                .orElseThrow(() -> new AssessmentNotFoundException(id));
    }

    @Transactional(readOnly = true)
    public Assessment findBySessionId(Long sessionId) {
        return assessmentRepository.findBySessionIdAndIsCurrentVersionTrue(sessionId)
                .orElseThrow(() -> new AssessmentNotFoundException("Assessment not found for session: " + sessionId));
    }

    @Transactional(readOnly = true)
    public Assessment findByToken(String token) {
        return assessmentRepository.findBySecureToken(token)
                .orElseThrow(() -> new AssessmentNotFoundException("Assessment expired or token invalid."));
    }

    @Transactional(readOnly = true)
    public List<Question> getQuestions(Long assessmentId) {
        // FIXED: findByAssessmentIdOrderByDisplayOrderAsc → findByAssessment_IdOrderByDisplayOrderAsc
        return questionRepository.findByAssessment_IdOrderByDisplayOrderAsc(assessmentId);
    }

    // ═══════════════════════════════════════════════════════════════

    private void distributeLinks(Assessment assessment, Long sessionId) {
        List<Registration> registrations = registrationRepository.findBySessionId(sessionId);
        Session session = assessment.getSession();
        int distributed = 0;

        for (Registration reg : registrations) {
            Student student = reg.getStudent();
            if (!attendanceService.isEligibleForAssessment(student.getId(), sessionId)) continue;

            int nextAttempt = attemptRepository.findMaxAttemptNumber(student.getId(), assessment.getId()) + 1;

            AssessmentAttempt attempt = AssessmentAttempt.builder()
                    .student(student)
                    .assessment(assessment)
                    .attemptNumber(nextAttempt)
                    .build();
            attemptRepository.save(attempt);

            Map<String, String> payload = Map.of(
                    "studentName", student.getFullName(),
                    "sessionName", session.getSessionName(),
                    "duration", assessment.getDurationMinutes().toString(),
                    "assessmentLink", buildLink(assessment, student.getId())
            );
            emailQueueService.queueEmail(student, EmailType.ASSESSMENT_INVITATION, payload, null);
            distributed++;
        }
        log.info("[ASSESSMENT] Links distributed to {} students for assessmentId={}", distributed, assessment.getId());
    }

    private String buildLink(Assessment assessment, Long studentId) {
        return baseUrl + "/assessment/take"
                + "?token=" + assessment.getSecureToken()
                + "&studentId=" + studentId
                + "&assessmentId=" + assessment.getId();
    }

    private Question saveQuestion(Assessment assessment, QuestionRequest req) {
        Question q = Question.builder().assessment(assessment).build();
        applyQuestionFields(q, req);
        return questionRepository.save(q);
    }

    private void applyQuestionFields(Question q, QuestionRequest req) {
        q.setQuestionText(req.getQuestionText());
        q.setQuestionType(req.getQuestionType());
        q.setCorrectAnswer(req.getCorrectAnswer());
        q.setMarks(req.getMarks());
        q.setDifficultyLevel(req.getDifficultyLevel() != null ? req.getDifficultyLevel() : DifficultyLevel.MEDIUM);
        q.setDisplayOrder(req.getDisplayOrder() != null ? req.getDisplayOrder() : 0);
        q.setIsMandatory(req.getIsMandatory() != null ? req.getIsMandatory() : true);

        if (req.getOptions() != null && !req.getOptions().isEmpty()) {
            try {
                q.setOptionsJson(objectMapper.writeValueAsString(req.getOptions()));
            } catch (JsonProcessingException e) {
                q.setOptionsJson(null);
            }
        } else {
            q.setOptionsJson(null);
        }
    }
}