package com.tamsen.rfidreport.model;
import com.tamsen.rfidreport.enums.AuditAction;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * Immutable audit trail. Every significant action in the system is recorded here.
 * referenceId is the PK of the affected entity (session, student, attempt, etc.).
 */
@Entity
@Table(name = "assessment_audit_logs")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AssessmentAuditLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "action", nullable = false, length = 50)
    private AuditAction action;

    /**
     * Entity type affected, e.g. "SESSION", "REGISTRATION", "ATTEMPT"
     */
    @Column(name = "entity_type", nullable = false, length = 50)
    private String entityType;

    /**
     * PK of the affected entity
     */
    @Column(name = "reference_id")
    private Long referenceId;

    /**
     * Human-readable description of what happened
     */
    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    /**
     * User or system actor who performed the action
     */
    @Column(name = "performed_by", length = 100)
    private String performedBy;

    @Column(name = "ip_address", length = 50)
    private String ipAddress;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
