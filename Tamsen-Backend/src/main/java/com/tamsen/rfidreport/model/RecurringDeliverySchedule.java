package com.tamsen.rfidreport.model;
import com.tamsen.rfidreport.enums.ScheduleStatus;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;

/**
 * One row per registered student on a recurring session.
 *
 * KEY DESIGN: recurrenceIntervalDays, recurrenceEndDate, stopOnPass are
 * NEVER stored here — always read live from the parent Session.
 * assignedAssessmentVersion is the ONE exception — deliberately frozen at
 * creation time per spec C.3.
 *
 * assessmentId is a raw Long (not @ManyToOne) because it points to a
 * potentially historical/non-current Assessment version.
 */
@Entity
@Table(name = "recurring_delivery_schedules",
        uniqueConstraints = @UniqueConstraint(columnNames = {"session_id", "student_id"}))
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class RecurringDeliverySchedule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "session_id", nullable = false)
    private Long sessionId;

    @Column(name = "assessment_id", nullable = false)
    private Long assessmentId;

    @Column(name = "student_id", nullable = false)
    private Long studentId;

    @Column(name = "registration_id", nullable = false)
    private Long registrationId;

    @Column(name = "registration_date", nullable = false)
    private LocalDate registrationDate;

    /** Frozen at creation — the Assessment.version that was current when this student registered */
    @Column(name = "assigned_assessment_version", nullable = false)
    private Integer assignedAssessmentVersion;

    @Column(name = "last_delivery_date")
    private LocalDate lastDeliveryDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private ScheduleStatus status = ScheduleStatus.ACTIVE;

    /** Optimistic locking — prevents concurrent scheduler duplicates (spec C.2) */
    @Version
    private Long version;
}