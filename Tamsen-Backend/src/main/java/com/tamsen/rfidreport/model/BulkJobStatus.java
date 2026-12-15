

package com.tamsen.rfidreport.model;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Entity
@Table(name = "bulkjobstatus")
@Getter
@Setter

public class BulkJobStatus {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long jobId;

    private String jobName;
    private String status; // started, running, done, failed
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private String userId;
    private int processedCount;
    private int totalCount;
    private int failedCount;

    // getters and setters


}