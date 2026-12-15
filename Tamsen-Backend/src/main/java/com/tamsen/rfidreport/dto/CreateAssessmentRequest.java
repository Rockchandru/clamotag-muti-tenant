package com.tamsen.rfidreport.dto;
import jakarta.validation.constraints.*;
import lombok.*;
import java.math.BigDecimal;
import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CreateAssessmentRequest {

    @NotNull(message = "Session ID is required")
    private Long sessionId;

    @NotBlank(message = "Assessment title is required")
    private String title;

    @NotNull(message = "Questions to display is required")
    @Min(value = 1, message = "Questions to display must be at least 1")
    private Integer questionsToDisplay;

    @NotNull(message = "Total marks is required")
    @Min(value = 1, message = "Total marks must be at least 1")
    private Integer totalMarks;

    @NotNull(message = "Pass percentage is required")
    @DecimalMin(value = "0.0", message = "Pass percentage must be at least 0")
    @DecimalMax(value = "100.0", message = "Pass percentage must not exceed 100")
    private BigDecimal passPercentage;

    @NotNull(message = "Duration is required")
    @Min(value = 1, message = "Duration must be at least 1 minute")
    private Integer durationMinutes;

    private String createdBy;

    /**
     * If true, create a new assessment version.
     * If false, update the current draft version.
     * Default is false.
     */
    @Builder.Default
    private Boolean createNewVersion = false;

    private List<QuestionRequest> questions;
}