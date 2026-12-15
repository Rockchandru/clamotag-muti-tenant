package com.tamsen.rfidreport.model;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.tamsen.rfidreport.enums.EmailQueueStatus;
import com.tamsen.rfidreport.enums.EmailType;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * Email queue record. Emails are never sent directly; they are always queued here first.
 * The EmailScheduler picks up PENDING records every 10 minutes and processes them.
 *
 * payloadJson stores any extra data the email template needs, e.g.:
 * {"assessmentLink":"https://...","duration":"30","sessionName":"Safety Training"}
 */
@Entity
@Table(name = "email_queue")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EmailQueue {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @JsonIgnore


    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "student_id", nullable = false)
    private Student student;

    @Column(name = "email", nullable = false, length = 255)
    private String email;

    @Enumerated(EnumType.STRING)
    @Column(name = "email_type", nullable = false, length = 50)
    private EmailType emailType;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    @Builder.Default
    private EmailQueueStatus status = EmailQueueStatus.PENDING;

    @Column(name = "retry_count", nullable = false)
    @Builder.Default
    private Integer retryCount = 0;

    /**
     * Maximum retry attempts before marking FAILED permanently.
     */
    @Column(name = "max_retries", nullable = false)
    @Builder.Default
    private Integer maxRetries = 3;

    @Column(name = "scheduled_time")
    private LocalDateTime scheduledTime;

    @Column(name = "sent_time")
    private LocalDateTime sentTime;

    @Column(name = "last_error", columnDefinition = "TEXT")
    private String lastError;

    /**
     * JSON payload with template variables needed to build the email body.
     */
    @Column(name = "payload_json", columnDefinition = "TEXT")
    private String payloadJson;

    /**
     * Paths (comma-separated) of PDF attachments to send with this email.
     */
    @Column(name = "attachment_paths", columnDefinition = "TEXT")
    private String attachmentPaths;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
