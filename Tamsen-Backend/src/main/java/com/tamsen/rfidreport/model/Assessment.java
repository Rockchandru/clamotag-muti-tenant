package com.tamsen.rfidreport.model;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.tamsen.rfidreport.enums.AssessmentStatus;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Stores versioned assessments for a session.
 * One Session -> Many Assessment versions.
 * One Assessment -> Many Questions.
 */
@Entity
@Table(name = "assessments")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Assessment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * Multiple assessment versions can belong to the same session.
     */
    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "session_id", nullable = false)
    private Session session;

    @Column(name = "title", nullable = false, length = 255)
    private String title;

    @Column(name = "total_questions", nullable = false)
    private Integer totalQuestions;

    /**
     * Number of questions to display to each student
     * (can be <= totalQuestions for random subset).
     */
    @Column(name = "questions_to_display", nullable = false)
    private Integer questionsToDisplay;

    @Column(name = "total_marks", nullable = false)
    private Integer totalMarks;

    @Column(name = "pass_percentage", nullable = false, precision = 5, scale = 2)
    private BigDecimal passPercentage;

    /**
     * Duration in minutes.
     */
    @Column(name = "duration_minutes", nullable = false)
    private Integer durationMinutes;

    @Enumerated(EnumType.STRING)
    @Column(name = "assessment_status", nullable = false, length = 20)
    @Builder.Default
    private AssessmentStatus assessmentStatus = AssessmentStatus.DRAFT;

    /**
     * Secure token generated on assessment activation.
     * Embedded in every student assessment link.
     */
    @Column(name = "secure_token", length = 255)
    private String secureToken;

    /**
     * Timestamp when the assessment was activated.
     */
    @Column(name = "activated_at")
    private LocalDateTime activatedAt;

    /**
     * Whether questions are locked after activation.
     */
    @Column(name = "questions_locked", nullable = false)
    @Builder.Default
    private Boolean questionsLocked = false;

    /* ==========================================================
       Versioning Fields
       ========================================================== */

    @Column(name = "version", nullable = false)
    @Builder.Default
    private Integer version = 1;

    @Column(name = "is_current_version", nullable = false)
    @Builder.Default
    private Boolean isCurrentVersion = true;

    @Column(name = "effective_from")
    private LocalDateTime effectiveFrom;

    @Column(name = "previous_version_id")
    private Long previousVersionId;

    /* ==========================================================
       Audit Fields
       ========================================================== */

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Column(name = "created_by", length = 100)
    private String createdBy;

    /* ==========================================================
       Questions
       ========================================================== */

    @JsonIgnore
    @OneToMany(
            mappedBy = "assessment",
            cascade = CascadeType.ALL,
            orphanRemoval = true,
            fetch = FetchType.LAZY
    )
    @OrderBy("displayOrder ASC")
    @Builder.Default
    private List<Question> questions = new ArrayList<>();
}