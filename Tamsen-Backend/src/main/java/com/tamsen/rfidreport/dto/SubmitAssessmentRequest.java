package com.tamsen.rfidreport.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.*;

import java.util.Map;

/**
 * Payload submitted by the student when they complete their assessment.
 * answers: map of questionId → student's answer string.
 * For MULTIPLE_CHOICE: value is a JSON array string e.g. "[\"A\",\"C\"]".
 */
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class SubmitAssessmentRequest {

    @NotNull(message = "Assessment ID is required")
    private Long assessmentId;

    @NotBlank(message = "Secure token is required")
    private String secureToken;

    @NotNull(message = "Student ID is required")
    private Long studentId;

    /**
     * Map<questionId, studentAnswer>
     */
    @NotNull(message = "Answers are required")
    private Map<Long, String> answers;

    /**
     * Time taken by the student in seconds.
     */
    private Long timeTakenSeconds;

    private String ipAddress;
    private String browserDetails;
}
