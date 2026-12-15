package com.tamsen.rfidreport.model;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/**
 * Certificate Template.
 *
 * sessionId is OPTIONAL:
 *   - NULL  -> GLOBAL template. Used as the fallback for any session that
 *              doesn't have its own active template.
 *   - value -> SESSION-SPECIFIC template. Used ONLY when generating
 *              certificates for that exact session.
 *
 * NOTE: adjust package name / base entity conventions (auditing, etc.) to
 * match the rest of your codebase if they differ from this skeleton.
 */
@Entity
@Table(name = "certificate_templates")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CertificateTemplate {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String templateName;

    @Column(nullable = false)
    private String certificateTitle;

    @Column(length = 1000)
    private String footerText;

    @Column(length = 4000)
    private String bodyContent;

    private String logoPath;

    private String signaturePath;

    private String backgroundImagePath;

    /**
     * NULL = global fallback template.
     * Non-null = belongs to that one session only.
     */
    @Column(name = "session_id")
    private Long sessionId;

    @Builder.Default
    @Column(nullable = false)
    private Boolean isActive = true;

    private String createdBy;

    @Column(updatable = false)
    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }
}