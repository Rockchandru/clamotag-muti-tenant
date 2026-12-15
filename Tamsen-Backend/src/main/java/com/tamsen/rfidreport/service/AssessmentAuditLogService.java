package com.tamsen.rfidreport.service;
import com.tamsen.rfidreport.enums.AuditAction;
import com.tamsen.rfidreport.model.AssessmentAuditLog;
import com.tamsen.rfidreport.repository.AssessmentAuditLogRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

/**
 * Assessment-specific audit log service.
 * Completely separate from the existing RFID audit service.
 *
 * All imports use com.tamsen.rfidreport.assessment.* only.
 * Does NOT touch com.tamsen.rfidreport.service.AuditLogService (existing RFID).
 *
 * Writes asynchronously (@Async) — never blocks the main request thread.
 * All failures are caught and logged — never propagated to caller.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AssessmentAuditLogService {

    // FIXED: injects AssessmentAuditLogRepository (not itself, not the RFID repo)
    private final AssessmentAuditLogRepository auditLogRepository;

    /**
     * Full audit write with IP address.
     * Called from services: SessionService, RegistrationService,
     * AttendanceService, AssessmentService, PostEvaluationService.
     */
    @Async
    public void log(AuditAction action,
                    String entityType,
                    Long referenceId,
                    String description,
                    String performedBy,
                    String ipAddress) {
        try {
            // FIXED: builds AssessmentAuditLog (not the RFID AuditLog entity)
            AssessmentAuditLog entry = AssessmentAuditLog.builder()
                    .action(action)
                    .entityType(entityType)
                    .referenceId(referenceId)
                    .description(description)
                    .performedBy(performedBy != null ? performedBy : "SYSTEM")
                    .ipAddress(ipAddress)
                    .build();

            // FIXED: auditLogRepository is AssessmentAuditLogRepository
            // which extends JpaRepository — .save() exists
            auditLogRepository.save(entry);

            log.debug("[ASSESSMENT_AUDIT] {} on {} id={} by={}",
                    action, entityType, referenceId, performedBy);

        } catch (Exception ex) {
            log.error("[ASSESSMENT_AUDIT] Failed action={} entity={} ref={}: {}",
                    action, entityType, referenceId, ex.getMessage());
        }
    }

    /**
     * Convenience overload without IP address.
     * Most internal service calls use this version.
     */
    @Async
    public void log(AuditAction action,
                    String entityType,
                    Long referenceId,
                    String description,
                    String performedBy) {
        log(action, entityType, referenceId, description, performedBy, null);
    }
}
