package com.tamsen.rfidreport.event;

import java.nio.file.Path;

public class BulkJobCreatedEvent {
    private final Long jobId;
    private final Path filePath;
    private final String originalFilename;
    private final String userId;

    public BulkJobCreatedEvent(Long jobId, Path filePath, String originalFilename, String userId) {
        this.jobId = jobId;
        this.filePath = filePath;
        this.originalFilename = originalFilename;
        this.userId = userId;
    }

    public Long getJobId() { return jobId; }
    public Path getFilePath() { return filePath; }
    public String getOriginalFilename() { return originalFilename; }
    public String getUserId() { return userId; }
}
