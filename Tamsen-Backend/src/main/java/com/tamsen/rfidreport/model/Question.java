package com.tamsen.rfidreport.model;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.tamsen.rfidreport.enums.DifficultyLevel;
import com.tamsen.rfidreport.enums.QuestionType;
import jakarta.persistence.*;
import lombok.*;

/**
 * A single question in an assessment.
 * Options are stored as a JSON array string, e.g. ["A) Option1","B) Option2"].
 * correctAnswer stores the key value, e.g. "B" or "True" for TRUE_FALSE questions.
 */
@Entity
@Table(name = "questions")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Question {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @JsonIgnore


    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "assessment_id", nullable = false)
    private Assessment assessment;

    @Column(name = "question_text", nullable = false, columnDefinition = "TEXT")
    private String questionText;

    @Enumerated(EnumType.STRING)
    @Column(name = "question_type", nullable = false, length = 30)
    private QuestionType questionType;

    /**
     * JSON array of options. For TRUE_FALSE this is ["True","False"].
     * For SHORT_ANSWER this is null/empty.
     */
    @Column(name = "options_json", columnDefinition = "TEXT")
    private String optionsJson;

    /**
     * Correct answer key. For MULTIPLE_CHOICE this may be a JSON array e.g. ["A","C"].
     * For SINGLE_CHOICE / TRUE_FALSE it is a single string e.g. "B".
     */
    @Column(name = "correct_answer", nullable = false, length = 500)
    private String correctAnswer;

    @Column(name = "marks", nullable = false)
    @Builder.Default
    private Integer marks = 1;

    @Enumerated(EnumType.STRING)
    @Column(name = "difficulty_level", nullable = false, length = 20)
    @Builder.Default
    private DifficultyLevel difficultyLevel = DifficultyLevel.MEDIUM;

    @Column(name = "display_order", nullable = false)
    @Builder.Default
    private Integer displayOrder = 0;

    @Column(name = "is_mandatory", nullable = false)
    @Builder.Default
    private Boolean isMandatory = true;
}
