package com.tamsen.rfidreport.service;
import com.tamsen.rfidreport.dto.SubmitAssessmentRequest;
import com.tamsen.rfidreport.enums.AssessmentStatus;
import com.tamsen.rfidreport.enums.AttemptResult;
import com.tamsen.rfidreport.exception.AssessmentAccessDeniedException;
import com.tamsen.rfidreport.model.*;
import com.tamsen.rfidreport.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.*;

/**
 * Core evaluation engine.
 *
 * Security gate (8 checks) → evaluate answers → persist result → post-eval.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class EvaluationEngine {

    private final AssessmentRepository        assessmentRepository;
    private final AssessmentAttemptRepository attemptRepository;
    private final StudentRepository           studentRepository;
    private final RegistrationRepository      registrationRepository;
    private final AttendanceService           attendanceService;
    private final StudentAnswerRepository     studentAnswerRepository;
    private final QuestionRepository          questionRepository;
    private final PostEvaluationService       postEvaluationService;
    private final com.fasterxml.jackson.databind.ObjectMapper objectMapper;

    @Transactional
    public AssessmentAttempt submitAndEvaluate(SubmitAssessmentRequest req) {
        log.info("[EVAL] studentId={} assessmentId={} submitting",
                req.getStudentId(), req.getAssessmentId());

        // ── Security Gate ─────────────────────────────────────────────────────

        Student student = studentRepository.findById(req.getStudentId())
                .orElseThrow(() -> new AssessmentAccessDeniedException("Assessment access denied."));

        Assessment assessment = assessmentRepository.findById(req.getAssessmentId())
                .orElseThrow(() -> new AssessmentAccessDeniedException("Session not found."));

        if (assessment.getSecureToken() == null ||
                !assessment.getSecureToken().equals(req.getSecureToken())) {
            throw new AssessmentAccessDeniedException("Assessment expired.");
        }

        if (assessment.getAssessmentStatus() != AssessmentStatus.ACTIVE) {
            throw new AssessmentAccessDeniedException("Assessment access denied.");
        }

        Long sessionId = assessment.getSession().getId();

        if (!registrationRepository.existsByStudentIdAndSessionId(req.getStudentId(), sessionId)) {
            throw new AssessmentAccessDeniedException("Assessment access denied.");
        }

        if (!attendanceService.isEligibleForAssessment(req.getStudentId(), sessionId)) {
            throw new AssessmentAccessDeniedException("Attendance not marked as present.");
        }

        boolean alreadyPassed = attemptRepository.existsByStudentIdAndAssessmentIdAndResult(
                req.getStudentId(), req.getAssessmentId(), AttemptResult.PASS);
        if (alreadyPassed) {
            throw new AssessmentAccessDeniedException("Assessment already submitted.");
        }

        AssessmentAttempt attempt = attemptRepository
                .findByStudentIdAndAssessmentIdAndResult(
                        req.getStudentId(), req.getAssessmentId(), AttemptResult.IN_PROGRESS)
                .orElseThrow(() -> new AssessmentAccessDeniedException("Assessment access denied."));

        // ── Evaluation ────────────────────────────────────────────────────────

        // FIXED: correct method name matching QuestionRepository
        List<Question> questions = questionRepository.findByAssessment_IdOrderByDisplayOrderAsc(req.getAssessmentId());

        Map<Long, String> answers = req.getAnswers();

        int totalQ   = questions.size();
        int answered = 0;
        int correct  = 0;
        int wrong    = 0;
        int obtained = 0;

        List<StudentAnswer> studentAnswers = new ArrayList<>();

        for (Question q : questions) {
            String studentAnswer = answers.get(q.getId());
            boolean isSkipped = (studentAnswer == null || studentAnswer.isBlank());

            if (!isSkipped) answered++;

            boolean isCorrect    = false;
            int marksAwarded     = 0;

            if (!isSkipped) {
                isCorrect = compare(q, studentAnswer);
                if (isCorrect) {
                    correct++;
                    marksAwarded = q.getMarks();
                    obtained    += q.getMarks();
                } else {
                    wrong++;
                }
            }

            studentAnswers.add(StudentAnswer.builder()
                    .attempt(attempt)
                    .question(q)
                    .studentAnswer(isSkipped ? null : studentAnswer)
                    .isCorrect(isSkipped ? null : isCorrect)
                    .marksAwarded(marksAwarded)
                    .build());
        }

        studentAnswerRepository.saveAll(studentAnswers);

        int skipped    = totalQ - answered;
        int totalMarks = assessment.getTotalMarks();

        BigDecimal percentage = BigDecimal.ZERO;
        if (totalMarks > 0) {
            percentage = BigDecimal.valueOf(obtained)
                    .divide(BigDecimal.valueOf(totalMarks), 2, RoundingMode.HALF_UP)
                    .multiply(BigDecimal.valueOf(100));
        }

        boolean passed  = percentage.compareTo(assessment.getPassPercentage()) >= 0;
        AttemptResult result = passed ? AttemptResult.PASS : AttemptResult.FAIL;

        // ── Persist result ────────────────────────────────────────────────────

        attempt.setTotalQuestions(totalQ);
        attempt.setAnsweredQuestions(answered);
        attempt.setSkippedQuestions(skipped);
        attempt.setCorrectAnswers(correct);
        attempt.setWrongAnswers(wrong);
        attempt.setObtainedMarks(BigDecimal.valueOf(obtained));
        attempt.setTotalMarks(BigDecimal.valueOf(totalMarks));
        attempt.setPercentage(percentage);
        attempt.setPassFlag(passed);
        attempt.setResult(result);
        attempt.setSubmittedAt(LocalDateTime.now());
        attempt.setTimeTakenSeconds(req.getTimeTakenSeconds());
        attempt.setIpAddress(req.getIpAddress());
        attempt.setBrowserDetails(req.getBrowserDetails());

        attempt = attemptRepository.save(attempt);

        attempt.setStudent(student);
        attempt.setAssessment(assessment);

        log.info("[EVAL] studentId={} assessmentId={} attempt={} obtained={}/{} {}% → {}",
                student.getId(), assessment.getId(), attempt.getAttemptNumber(),
                obtained, totalMarks, percentage, result);

        // ── Post-evaluation (PDF + certificate + email) ───────────────────────
        postEvaluationService.process(attempt);

        return attempt;
    }

    private boolean compare(Question q, String studentAnswer) {
        String correct = q.getCorrectAnswer();
        if (correct == null || studentAnswer == null) return false;

        return switch (q.getQuestionType()) {
            case SINGLE_CHOICE, TRUE_FALSE, SHORT_ANSWER ->
                    correct.trim().equalsIgnoreCase(studentAnswer.trim());
            case MULTIPLE_CHOICE ->
                    compareMultipleChoice(correct, studentAnswer);
        };
    }

    private boolean compareMultipleChoice(String correctJson, String studentJson) {
        try {
            return toSortedSet(correctJson).equals(toSortedSet(studentJson));
        } catch (Exception e) {
            log.warn("[EVAL] Multiple-choice comparison failed: {}", e.getMessage());
            return false;
        }
    }

    private Set<String> toSortedSet(String json) throws Exception {
        Set<String> set = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        if (json.trim().startsWith("[")) {
            List<String> list = objectMapper.readValue(json,
                    objectMapper.getTypeFactory().constructCollectionType(List.class, String.class));
            list.forEach(s -> set.add(s.trim()));
        } else {
            set.add(json.trim());
        }
        return set;
    }
}