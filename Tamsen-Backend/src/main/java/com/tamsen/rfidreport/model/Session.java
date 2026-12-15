package com.tamsen.rfidreport.model;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.tamsen.rfidreport.enums.SessionStatus;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;


// ═══ REMOVED: @OneToOne back-references to RegistrationForm and Assessment ═══
// With versioning, multiple forms/assessments can exist per session.
// These back-references were @JsonIgnore and never used in API responses or
// service logic — all lookups go through repositories. Removing them prevents
// cascade issues and avoids unique constraint conflicts with multiple versions.


@Entity
@Table(name = "assessment_sessions")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Session {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "session_name", nullable = false, length = 255)
    private String sessionName;

    @Column(name = "session_code", unique = true, nullable = false, length = 50)
    private String sessionCode;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @Column(name = "session_date", nullable = false)
    private LocalDate sessionDate;

    @Column(name = "start_time", nullable = false)
    private LocalTime startTime;

    @Column(name = "end_time", nullable = false)
    private LocalTime endTime;

    @Column(name = "location", nullable = false, length = 255)
    private String location;

    @Column(name = "maximum_participants", nullable = false)
    private Integer maximumParticipants;

    @Column(name = "registration_start_date", nullable = false)
    private LocalDate registrationStartDate;

    @Column(name = "registration_end_date", nullable = false)
    private LocalDate registrationEndDate;

    @Column(name = "assessment_duration_minutes", nullable = false)
    private Integer assessmentDurationMinutes;

    @Column(name = "passing_percentage", nullable = false, precision = 5, scale = 2)
    private BigDecimal passingPercentage;

    @Enumerated(EnumType.STRING)
    @Column(name = "session_status", nullable = false, length = 30)
    @Builder.Default
    private SessionStatus sessionStatus = SessionStatus.DRAFT;

    @Column(name = "allow_late_attendance", nullable = false)
    @Builder.Default
    private Boolean allowLateAttendance = false;

    // ═══ RECURRING FIELDS (NEW — spec Part A.1) ═══

    @Column(name = "is_recurring", nullable = false)
    @Builder.Default
    private Boolean isRecurring = false;

    @Column(name = "recurrence_interval_days")
    private Integer recurrenceIntervalDays;

    @Column(name = "recurrence_end_date")
    private LocalDate recurrenceEndDate;

    @Column(name = "stop_on_pass", nullable = false)
    @Builder.Default
    private Boolean stopOnPass = true;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Column(name = "created_by", length = 100)
    private String createdBy;

    @JsonIgnore
    @OneToMany(mappedBy = "session",
            cascade = {CascadeType.PERSIST, CascadeType.MERGE},
            fetch = FetchType.LAZY)
    @Builder.Default
    private List<Registration> registrations = new ArrayList<>();
}