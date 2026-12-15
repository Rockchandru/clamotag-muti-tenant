package com.tamsen.rfidreport.repository;

import com.tamsen.rfidreport.enums.AuditAction;
import com.tamsen.rfidreport.model.AssessmentAuditLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

@Repository


    /**
     * Repository for assessment audit logs.
     * Completely separate from the existing RFID AuditLogRepository.
     * All imports use com.tamsen.rfidreport.assessment.* only.
     */

    public interface AssessmentAuditLogRepository
            extends JpaRepository<AssessmentAuditLog, Long> {

        List<AssessmentAuditLog> findByEntityTypeAndReferenceId(
                String entityType, Long referenceId);

        Page<AssessmentAuditLog> findByActionAndCreatedAtBetween(
                AuditAction action,
                LocalDateTime from,
                LocalDateTime to,
                Pageable pageable);

        Page<AssessmentAuditLog> findByCreatedAtBetween(
                LocalDateTime from,
                LocalDateTime to,
                Pageable pageable);
    }
