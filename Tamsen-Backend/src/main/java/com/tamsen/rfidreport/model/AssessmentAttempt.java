package com.tamsen.rfidreport.model;
import com.tamsen.rfidreport.enums.AttemptResult;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Tracks each attempt a student makes for an assessment.
 * A student may have multiple attempts (re-assessment after fail).
 * attemptNumber starts at 1 and increments per student per assessment.
 */
@Entity
@Table(name = "assessment_attempts")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AssessmentAttempt {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "student_id", nullable = false)
    private Student student;

    @JsonIgnore


    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "assessment_id", nullable = false)
    private Assessment assessment;

    @Column(name = "attempt_number", nullable = false)
    private Integer attemptNumber;

    @Enumerated(EnumType.STRING)
    @Column(name = "result", nullable = false, length = 20)
    @Builder.Default
    private AttemptResult result = AttemptResult.IN_PROGRESS;

    @Column(name = "total_questions")
    private Integer totalQuestions;

    @Column(name = "answered_questions")
    private Integer answeredQuestions;

    @Column(name = "skipped_questions")
    private Integer skippedQuestions;

    @Column(name = "correct_answers")
    private Integer correctAnswers;

    @Column(name = "wrong_answers")
    private Integer wrongAnswers;

    @Column(name = "obtained_marks", precision = 8, scale = 2)
    private BigDecimal obtainedMarks;

    @Column(name = "total_marks", precision = 8, scale = 2)
    private BigDecimal totalMarks;

    @Column(name = "percentage", precision = 5, scale = 2)
    private BigDecimal percentage;

    @Column(name = "pass_flag")
    private Boolean passFlag;

    @Column(name = "submitted_at")
    private LocalDateTime submittedAt;

    /**
     * Time taken in seconds
     */
    @Column(name = "time_taken_seconds")
    private Long timeTakenSeconds;

    @Column(name = "ip_address", length = 50)
    private String ipAddress;

    @Column(name = "browser_details", length = 500)
    private String browserDetails;

    /**
     * Path to the generated assessment response PDF
     */
    @Column(name = "response_pdf_path", length = 500)
    private String responsePdfPath;

    @CreationTimestamp
    @Column(name = "started_at", updatable = false)
    private LocalDateTime startedAt;

    @JsonIgnore


    @OneToMany(mappedBy = "attempt", cascade = CascadeType.ALL, fetch = FetchType.LAZY)
    @Builder.Default
    private List<StudentAnswer> studentAnswers = new ArrayList<>();

    @JsonIgnore


    @OneToOne(mappedBy = "attempt", cascade = CascadeType.ALL, fetch = FetchType.LAZY)
    private Certificate certificate;
}
