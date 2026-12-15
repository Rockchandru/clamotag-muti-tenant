package com.tamsen.rfidreport.model;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Stores versioned registration forms for a session.
 * One Session -> Many RegistrationForm versions.
 * One RegistrationForm -> Many FormFields.
 */
@Entity
@Table(name = "registration_forms")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RegistrationForm {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * Multiple versions of a registration form can belong to the same session.
     */
    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "session_id", nullable = false)
    private Session session;

    @Column(name = "form_title", nullable = false, length = 255)
    private String formTitle;

    @Column(name = "is_published", nullable = false)
    @Builder.Default
    private Boolean isPublished = false;

    /* ==========================================================
       Versioning Fields
       ========================================================== */

    @Column(name = "version", nullable = false)
    @Builder.Default
    private Integer version = 1;

    @Column(name = "is_current_version", nullable = false)
    @Builder.Default
    private Boolean isCurrentVersion = true;

    @Column(name = "effective_from")
    private LocalDateTime effectiveFrom;

    @Column(name = "previous_version_id")
    private Long previousVersionId;

    /* ==========================================================
       Audit Fields
       ========================================================== */

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    /* ==========================================================
       Form Fields
       ========================================================== */

    @OneToMany(
            mappedBy = "registrationForm",
            cascade = CascadeType.ALL,
            orphanRemoval = true,
            fetch = FetchType.LAZY
    )
    @OrderBy("displayOrder ASC")
    @Builder.Default
    private List<FormField> formFields = new ArrayList<>();
}