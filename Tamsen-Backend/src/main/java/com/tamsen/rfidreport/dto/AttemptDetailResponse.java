package com.tamsen.rfidreport.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Full attempt detail response — used by GET /api/assessments/attempts/{attemptId}
 *
 * Returns:
 *   - Student info (name, email, employeeId)
 *   - Session + assessment info
 *   - Score summary (marks, percentage, pass/fail)
 *   - Per-question detail (question text, student answer, correct answer, marks)
 *
 * This is the "view employee submission" API response.
 * Used by inspector to review exactly what each student answered.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public class AttemptDetailResponse {

    // ── Attempt info ──────────────────────────────────────────────────────────
    private Long          attemptId;
    private Integer       attemptNumber;
    private String        result;           // PASS / FAIL / IN_PROGRESS
    private Boolean       passFlag;

    // ── Score summary ─────────────────────────────────────────────────────────
    private Integer       totalQuestions;
    private Integer       answeredQuestions;
    private Integer       skippedQuestions;
    private Integer       correctAnswers;
    private Integer       wrongAnswers;
    private BigDecimal    obtainedMarks;
    private BigDecimal    totalMarks;
    private BigDecimal    percentage;
    private LocalDateTime submittedAt;
    private Long          timeTakenSeconds;

    // ── Student info ──────────────────────────────────────────────────────────
    private StudentInfo   student;

    // ── Session + assessment info ─────────────────────────────────────────────
    private SessionInfo   session;

    // ── Per-question answer detail ────────────────────────────────────────────
    private List<QuestionAnswerDetail> answers;

    // ── Certificate (if PASS) ─────────────────────────────────────────────────
    private CertificateInfo certificate;


    // ── Inner DTOs ────────────────────────────────────────────────────────────

    @Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
    public static class StudentInfo {
        private Long   id;
        private String fullName;
        private String email;
        private String employeeId;
        private String mobileNumber;
    }

    @Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
    public static class SessionInfo {
        private Long   sessionId;
        private String sessionCode;
        private String sessionName;
        private String location;
        private String sessionDate;
        private Long   assessmentId;
        private String assessmentTitle;
        private BigDecimal passPercentage;
        private Integer durationMinutes;
    }

    @Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class QuestionAnswerDetail {
        private Long    questionId;
        private Integer questionNumber;   // display order (1, 2, 3...)
        private String  questionText;
        private String  questionType;     // SINGLE_CHOICE / TRUE_FALSE etc.
        private String  studentAnswer;    // what the student submitted (null = skipped)
        private String  correctAnswer;    // the right answer
        private Boolean isCorrect;        // true / false / null (if skipped)
        private Boolean isSkipped;
        private Integer marksAwarded;
        private Integer totalMarks;
        private String  difficultyLevel;
    }

    @Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
    public static class CertificateInfo {
        private Long   certificateId;
        private String certificateNumber; // CERT-2026-00001
        private String issueDate;
        private String downloadUrl;       // /api/certificates/{id}/download
    }
}

