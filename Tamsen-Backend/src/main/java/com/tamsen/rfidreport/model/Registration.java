package com.tamsen.rfidreport.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * Links a student to a session.
 * The dynamic form submission is stored as a JSON blob in formDataJson.
 * Registration ID auto-formatted as REG-XXXX.
 */
@Entity
@Table(name = "registrations",
        uniqueConstraints = {
                @UniqueConstraint(columnNames = {"student_id", "session_id"})
        })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Registration {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * Human-readable registration ID, e.g. REG-1001
     */
    @Column(name = "registration_code", unique = true, nullable = false, length = 50)
    private String registrationCode;

    @JsonIgnore


    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "student_id", nullable = false)
    private Student student;

    @JsonIgnore


    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "session_id", nullable = false)
    private Session session;

    /**
     * Full dynamic form submission stored as JSON, e.g.
     * {"employeeId":"E001","department":"IT","experienceYears":"3"}
     */
    @Column(name = "form_data_json", columnDefinition = "TEXT")
    private String formDataJson;

    @CreationTimestamp
    @Column(name = "registered_at", updatable = false)
    private LocalDateTime registeredAt;
}
