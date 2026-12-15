package com.tamsen.rfidreport.dto;


import com.tamsen.rfidreport.enums.DifficultyLevel;
import com.tamsen.rfidreport.enums.QuestionType;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.*;

import java.util.List;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class QuestionRequest {

    private Long id; // null for new question

    @NotBlank(message = "Question text is required")
    private String questionText;

    @NotNull(message = "Question type is required")
    private QuestionType questionType;

    /**
     * For MULTIPLE_CHOICE / SINGLE_CHOICE / TRUE_FALSE.
     * Will be serialised to JSON.
     */
    private List<String> options;

    /**
     * For MULTIPLE_CHOICE, pass a list of correct answer keys.
     * For others, pass a single-element list or plain string.
     */
    @NotBlank(message = "Correct answer is required")
    private String correctAnswer;

    @NotNull
    @Min(value = 1, message = "Marks must be at least 1")
    private Integer marks;

    @Builder.Default
    private DifficultyLevel difficultyLevel = DifficultyLevel.MEDIUM;

    private Integer displayOrder;

    @Builder.Default
    private Boolean isMandatory = true;
}
