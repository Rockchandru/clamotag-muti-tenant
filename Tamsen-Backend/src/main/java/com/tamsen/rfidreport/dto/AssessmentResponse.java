package com.tamsen.rfidreport.dto;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.tamsen.rfidreport.model.Assessment;
import lombok.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Assessment response DTO.
 * Flattens session information to avoid Hibernate lazy proxy serialization.
 * Supports assessment versioning.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public class AssessmentResponse {

    private Long id;
    private String title;
    private Integer totalQuestions;
    private Integer questionsToDisplay;
    private Integer totalMarks;
    private BigDecimal passPercentage;
    private Integer durationMinutes;
    private String assessmentStatus;
    private String secureToken;
    private Boolean questionsLocked;
    private LocalDateTime activatedAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private String createdBy;

    /* ==========================================================
       Versioning Fields
       ========================================================== */

    private Integer version;
    private Boolean isCurrentVersion;
    private LocalDateTime effectiveFrom;
    private Long previousVersionId;

    /* ==========================================================
       Session Information
       ========================================================== */

    private Long sessionId;
    private String sessionCode;
    private String sessionName;
    private String sessionLocation;
    private String sessionDate;

    public static AssessmentResponse from(Assessment assessment) {

        AssessmentResponse dto = new AssessmentResponse();

        dto.setId(assessment.getId());
        dto.setTitle(assessment.getTitle());
        dto.setTotalQuestions(assessment.getTotalQuestions());
        dto.setQuestionsToDisplay(assessment.getQuestionsToDisplay());
        dto.setTotalMarks(assessment.getTotalMarks());
        dto.setPassPercentage(assessment.getPassPercentage());
        dto.setDurationMinutes(assessment.getDurationMinutes());

        if (assessment.getAssessmentStatus() != null) {
            dto.setAssessmentStatus(assessment.getAssessmentStatus().name());
        }

        dto.setSecureToken(assessment.getSecureToken());
        dto.setQuestionsLocked(assessment.getQuestionsLocked());
        dto.setActivatedAt(assessment.getActivatedAt());
        dto.setCreatedAt(assessment.getCreatedAt());
        dto.setUpdatedAt(assessment.getUpdatedAt());
        dto.setCreatedBy(assessment.getCreatedBy());

        /* ==========================================================
           Versioning
           ========================================================== */

        dto.setVersion(assessment.getVersion());
        dto.setIsCurrentVersion(assessment.getIsCurrentVersion());
        dto.setEffectiveFrom(assessment.getEffectiveFrom());
        dto.setPreviousVersionId(assessment.getPreviousVersionId());

        /* ==========================================================
           Session Information
           ========================================================== */

        if (assessment.getSession() != null) {
            try {
                dto.setSessionId(assessment.getSession().getId());
                dto.setSessionCode(assessment.getSession().getSessionCode());
                dto.setSessionName(assessment.getSession().getSessionName());
                dto.setSessionLocation(assessment.getSession().getLocation());

                if (assessment.getSession().getSessionDate() != null) {
                    dto.setSessionDate(
                            assessment.getSession().getSessionDate().toString()
                    );
                }

            } catch (Exception ignored) {
                // Session proxy not initialized.
            }
        }

        return dto;
    }
}