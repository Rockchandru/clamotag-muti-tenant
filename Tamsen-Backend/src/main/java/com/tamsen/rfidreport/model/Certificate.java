package com.tamsen.rfidreport.model;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Certificate generated when a student passes.
 * Certificate number auto-formatted as CERT-2026-00001.
 * The PDF is stored in the local file system; filePath holds the relative path.
 */
@Entity
@Table(name = "certificates")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Certificate {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @JsonIgnore


    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "attempt_id", nullable = false, unique = true)
    private AssessmentAttempt attempt;

    /**
     * e.g. CERT-2026-00001
     */
    @Column(name = "certificate_number", unique = true, nullable = false, length = 50)
    private String certificateNumber;

    /**
     * Relative file path, e.g. storage/certificates/CERT-2026-00001.pdf
     */
    @Column(name = "file_path", nullable = false, length = 500)
    private String filePath;

    @Column(name = "issue_date", nullable = false)
    private LocalDate issueDate;

    @CreationTimestamp
    @Column(name = "generated_at", updatable = false)
    private LocalDateTime generatedAt;
}
