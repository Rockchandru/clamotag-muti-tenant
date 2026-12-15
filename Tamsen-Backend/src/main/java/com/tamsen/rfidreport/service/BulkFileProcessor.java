package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.dto.StaffCreateRequest;
import com.tamsen.rfidreport.event.BulkJobCreatedEvent;
import com.tamsen.rfidreport.model.BulkJobStatus;
import com.tamsen.rfidreport.repository.BulkJobRepo;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;

@Service
@Slf4j
public class BulkFileProcessor {

    private final StaffManagementService staffService;
    private final BulkJobRepo            bulkJobRepo;
    private final BulkExcelchecker       bulkExcelchecker;

    public BulkFileProcessor(StaffManagementService staffService,
                             BulkJobRepo bulkJobRepo,
                             BulkExcelchecker bulkExcelchecker) {
        this.staffService     = staffService;
        this.bulkJobRepo      = bulkJobRepo;
        this.bulkExcelchecker = bulkExcelchecker;
    }

    @EventListener
    @Async("taskExecutor")
    public void onBulkJobCreated(BulkJobCreatedEvent event) {
        processFileAsync(event.getJobId(), event.getFilePath());
    }

    public void processFileAsync(Long jobId, Path filePath) {
        BulkJobStatus job = bulkJobRepo.findById(jobId).orElseThrow();

        try {
            job.setStatus("running");
            job.setUpdatedAt(LocalDateTime.now());
            bulkJobRepo.save(job);

            // ── parse XLS → List<StaffCreateRequest> ──────────────────
            List<StaffCreateRequest> rows;
            try (InputStream is = Files.newInputStream(filePath)) {
                rows = bulkExcelchecker.parse(is);
            }

            job.setTotalCount(rows.size());
            job.setUpdatedAt(LocalDateTime.now());
            bulkJobRepo.save(job);

            int processed = 0;
            int failed    = 0;

            for (int i = 0; i < rows.size(); i++) {
                StaffCreateRequest row = rows.get(i);
                try {
                    // ── write directly to NameMapping ──────────────────
                    staffService.addStaff(row);
                    processed++;
                } catch (IllegalArgumentException ex) {
                    log.warn("Row {} skipped – validation: {}", i + 1, ex.getMessage());
                    failed++;
                } catch (Exception ex) {
                    log.error("Row {} skipped – unexpected error: {}", i + 1, ex.getMessage(), ex);
                    failed++;
                }

                // persist progress after every row
                job.setProcessedCount(processed);
                job.setFailedCount(failed);
                job.setUpdatedAt(LocalDateTime.now());
                bulkJobRepo.save(job);
            }

            // ── final status ───────────────────────────────────────────
            if (failed == rows.size())  job.setStatus("failed");
            else if (failed > 0)        job.setStatus("completed_with_errors");
            else                        job.setStatus("done");

            job.setProcessedCount(processed);
            job.setFailedCount(failed);
            job.setTotalCount(rows.size());
            job.setUpdatedAt(LocalDateTime.now());
            bulkJobRepo.save(job);

        } catch (Exception ex) {
            log.error("Bulk import failed for job {}", jobId, ex);
            job.setStatus("failed");
            job.setUpdatedAt(LocalDateTime.now());
            bulkJobRepo.save(job);
        } finally {
            try {
                Files.deleteIfExists(filePath);
            } catch (Exception e) {
                log.warn("Failed to delete temp file {}", filePath, e);
            }
        }
    }
}































/*

package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.dto.EmployeeCreateRequest;
import com.tamsen.rfidreport.event.BulkJobCreatedEvent;
import com.tamsen.rfidreport.model.BulkJobStatus;
import com.tamsen.rfidreport.repository.BulkJobRepo;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;

@Service
@Slf4j
public class BulkFileProcessor {

    private final StaffManagementService staffService;
    private final BulkJobRepo bulkJobRepo;
    private final BulkExcelchecker bulkExcelchecker;

    public BulkFileProcessor(StaffManagementService staffService,
                             BulkJobRepo bulkJobRepo,
                             BulkExcelchecker bulkExcelchecker) {
        this.staffService = staffService;
        this.bulkJobRepo = bulkJobRepo;
        this.bulkExcelchecker = bulkExcelchecker;
    }

    @EventListener
    @Async("taskExecutor")
    public void onBulkJobCreated(BulkJobCreatedEvent event) {
        processFileAsync(event.getJobId(), event.getFilePath());
    }

    public void processFileAsync(Long jobId, Path filePath) {
        BulkJobStatus job = bulkJobRepo.findById(jobId).orElseThrow();

        try {
            job.setStatus("running");
            job.setUpdatedAt(LocalDateTime.now());
            bulkJobRepo.save(job);

            List<EmployeeCreateRequest> rows;
            try (InputStream is = Files.newInputStream(filePath)) {
                rows = bulkExcelchecker.parse(is);
            }

            job.setTotalCount(rows.size());
            bulkJobRepo.save(job);

            int processed = 0;
            int failed = 0;

            for (int i = 0; i < rows.size(); i++) {
                EmployeeCreateRequest row = rows.get(i);
                try {
                    staffService.addStaff(row);
                    processed++;
                } catch (IllegalArgumentException ex) {
                    log.warn("Row {} skipped due to validation error: {}", i + 1, ex.getMessage());
                    failed++;
                } catch (Exception ex) {
                    log.error("Row {} processing error, skipping: {}", i + 1, ex.getMessage(), ex);
                    failed++;
                }

                job.setProcessedCount(processed);
                job.setFailedCount(failed);
                job.setUpdatedAt(LocalDateTime.now());
                bulkJobRepo.save(job);
            }

            if (failed == rows.size()) job.setStatus("failed");
            else if (failed > 0) job.setStatus("completed_with_errors");
            else job.setStatus("done");

            job.setProcessedCount(processed);
            job.setFailedCount(failed);
            job.setTotalCount(rows.size());
            job.setUpdatedAt(LocalDateTime.now());
            bulkJobRepo.save(job);

        } catch (Exception ex) {
            job.setStatus("failed");
            job.setUpdatedAt(LocalDateTime.now());
            bulkJobRepo.save(job);
            log.error("Bulk import failed", ex);
        } finally {
            try {
                Files.deleteIfExists(filePath);
            } catch (Exception e) {
                log.warn("Failed to delete temp upload file {}", filePath, e);
            }
        }
    }
}

*/
