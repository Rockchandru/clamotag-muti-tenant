package com.tamsen.rfidreport.service;
import com.tamsen.rfidreport.dto.AttemptDetailResponse;
import com.tamsen.rfidreport.model.*;
import com.tamsen.rfidreport.repository.AssessmentAttemptRepository;
import com.tamsen.rfidreport.repository.CertificateRepository;
import com.tamsen.rfidreport.repository.RegistrationRepository;
import com.tamsen.rfidreport.repository.StudentAnswerRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.ArrayList;
import java.util.List;

/**
 * Builds the full attempt detail response for one student's submission.
 * this the new service, one student which  question- what answer given,
 * correct answer can view to seen the inspector
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AttemptDetailService {

    private final AssessmentAttemptRepository attemptRepository;
    private final StudentAnswerRepository studentAnswerRepository;
    private final CertificateRepository certificateRepository;
    private final RegistrationRepository registrationRepository;

    @Transactional(readOnly = true)
    public AttemptDetailResponse getAttemptDetail(Long attemptId) {
        log.info("[ATTEMPT_DETAIL] Fetching full detail for attemptId={}", attemptId);

        // Load attempt
        AssessmentAttempt attempt = attemptRepository.findById(attemptId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Attempt not found: " + attemptId));

        Student student    = attempt.getStudent();
        Assessment assessment = attempt.getAssessment();
        Session session    = assessment.getSession();

        // Load all student answers ordered by question display order
        List<StudentAnswer> rawAnswers =
                studentAnswerRepository.findByAttemptIdOrderByQuestionDisplayOrderAsc(attemptId);

        // Build per-question detail list
        List<AttemptDetailResponse.QuestionAnswerDetail> answerDetails = new ArrayList<>();
        int qNo = 1;
        for (StudentAnswer sa : rawAnswers) {
            Question q        = sa.getQuestion();
            boolean  skipped  = (sa.getStudentAnswer() == null
                    || sa.getStudentAnswer().isBlank());

            answerDetails.add(AttemptDetailResponse.QuestionAnswerDetail.builder()
                    .questionId(q.getId())
                    .questionNumber(qNo++)
                    .questionText(q.getQuestionText())
                    .questionType(q.getQuestionType().name())
                    .studentAnswer(sa.getStudentAnswer())
                    .correctAnswer(q.getCorrectAnswer())
                    .isCorrect(skipped ? null : sa.getIsCorrect())
                    .isSkipped(skipped)
                    .marksAwarded(sa.getMarksAwarded())
                    .totalMarks(q.getMarks())
                    .difficultyLevel(q.getDifficultyLevel().name())
                    .build());
        }

        // Build student info — merge employeeId from registration if available
        String employeeId = student.getEmployeeId();
        if (employeeId == null) {
            // Try to get from registration form data
            employeeId = registrationRepository
                    .findByStudentIdAndSessionId(student.getId(), session.getId())
                    .map(r -> extractEmployeeId(r.getFormDataJson()))
                    .orElse(null);
        }

        AttemptDetailResponse.StudentInfo studentInfo =
                AttemptDetailResponse.StudentInfo.builder()
                        .id(student.getId())
                        .fullName(student.getFullName())
                        .email(student.getEmail())
                        .employeeId(employeeId)
                        .mobileNumber(student.getMobileNumber())
                        .build();

        // Build session info
        AttemptDetailResponse.SessionInfo sessionInfo =
                AttemptDetailResponse.SessionInfo.builder()
                        .sessionId(session.getId())
                        .sessionCode(session.getSessionCode())
                        .sessionName(session.getSessionName())
                        .location(session.getLocation())
                        .sessionDate(session.getSessionDate().toString())
                        .assessmentId(assessment.getId())
                        .assessmentTitle(assessment.getTitle())
                        .passPercentage(assessment.getPassPercentage())
                        .durationMinutes(assessment.getDurationMinutes())
                        .build();

        // Build certificate info (only if student passed)
        AttemptDetailResponse.CertificateInfo certInfo = null;
        if (Boolean.TRUE.equals(attempt.getPassFlag())) {
            certificateRepository.findByAttemptId(attemptId).ifPresent(cert -> {
                // Note: intentionally using a final-equivalent variable to work in lambda
            });
            var certOpt = certificateRepository.findByAttemptId(attemptId);
            if (certOpt.isPresent()) {
                Certificate cert = certOpt.get();
                certInfo = AttemptDetailResponse.CertificateInfo.builder()
                        .certificateId(cert.getId())
                        .certificateNumber(cert.getCertificateNumber())
                        .issueDate(cert.getIssueDate().toString())
                        .downloadUrl("/api/certificates/" + cert.getId() + "/download")
                        .build();
            }
        }

        AttemptDetailResponse response = AttemptDetailResponse.builder()
                .attemptId(attempt.getId())
                .attemptNumber(attempt.getAttemptNumber())
                .result(attempt.getResult().name())
                .passFlag(attempt.getPassFlag())
                .totalQuestions(attempt.getTotalQuestions())
                .answeredQuestions(attempt.getAnsweredQuestions())
                .skippedQuestions(attempt.getSkippedQuestions())
                .correctAnswers(attempt.getCorrectAnswers())
                .wrongAnswers(attempt.getWrongAnswers())
                .obtainedMarks(attempt.getObtainedMarks())
                .totalMarks(attempt.getTotalMarks())
                .percentage(attempt.getPercentage())
                .submittedAt(attempt.getSubmittedAt())
                .timeTakenSeconds(attempt.getTimeTakenSeconds())
                .student(studentInfo)
                .session(sessionInfo)
                .answers(answerDetails)
                .certificate(certInfo)
                .build();

        log.info("[ATTEMPT_DETAIL] Built detail for attemptId={} student={} questions={}",
                attemptId, student.getEmail(), answerDetails.size());
        return response;
    }

    // Extracts employeeId from formDataJson string safely
    // e.g. {"employeeId":"EMP-001","department":"IT"}
    private String extractEmployeeId(String formDataJson) {
        if (formDataJson == null || formDataJson.isBlank()) return null;
        try {
            // Simple string extraction — avoids ObjectMapper dependency cycle
            int idx = formDataJson.indexOf("\"employeeId\"");
            if (idx == -1) return null;
            int colon = formDataJson.indexOf(":", idx);
            int start = formDataJson.indexOf("\"", colon) + 1;
            int end   = formDataJson.indexOf("\"", start);
            if (start > 0 && end > start) {
                return formDataJson.substring(start, end);
            }
        } catch (Exception e) {
            log.warn("[ATTEMPT_DETAIL] Could not extract employeeId from formDataJson");
        }
        return null;
    }
}
