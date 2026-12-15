package com.tamsen.rfidreport.dto;


import jakarta.validation.constraints.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CreateSessionRequest {

    @NotBlank(message = "Session name is required")
    private String sessionName;

    private String description;

    @NotNull(message = "Session date is required")
    private LocalDate sessionDate;

    @NotNull(message = "Start time is required")
    private LocalTime startTime;

    @NotNull(message = "End time is required")
    private LocalTime endTime;

    @NotBlank(message = "Location is required")
    private String location;

    @NotNull(message = "Maximum participants is required")
    @Min(value = 1, message = "Maximum participants must be at least 1")
    private Integer maximumParticipants;

    @NotNull(message = "Registration start date is required")
    private LocalDate registrationStartDate;

    @NotNull(message = "Registration end date is required")
    private LocalDate registrationEndDate;

    @NotNull(message = "Assessment duration is required")
    @Min(value = 1, message = "Assessment duration must be at least 1 minute")
    private Integer assessmentDurationMinutes;

    @NotNull(message = "Passing percentage is required")
    @DecimalMin(value = "0.0", message = "Passing percentage must be >= 0")
    @DecimalMax(value = "100.0", message = "Passing percentage must be <= 100")
    private BigDecimal passingPercentage;

    @Builder.Default
    private Boolean allowLateAttendance = false;

    private String createdBy;


    // ═══ RECURRING FIELDS (NEW — spec Part A.5) ═══

    private Boolean isRecurring;
    private Integer recurrenceIntervalDays;
    private LocalDate recurrenceEndDate;
    private Boolean stopOnPass;
}

