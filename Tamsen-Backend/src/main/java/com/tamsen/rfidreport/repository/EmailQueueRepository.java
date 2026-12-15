package com.tamsen.rfidreport.repository;

import com.tamsen.rfidreport.enums.EmailQueueStatus;
import com.tamsen.rfidreport.model.EmailQueue;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface EmailQueueRepository extends JpaRepository<EmailQueue, Long> {

    List<EmailQueue> findByStatusOrderByCreatedAtAsc(EmailQueueStatus status);

    /**
     * Fetch PENDING + RETRYING emails eligible for the next scheduler run.
     */
    @Query("""
            SELECT e FROM EmailQueue e
            WHERE e.status IN ('PENDING','RETRYING')
              AND e.retryCount < e.maxRetries
            ORDER BY e.createdAt ASC
            """)
    List<EmailQueue> findEligibleForProcessing();

    /**
     * Permanently failed (maxRetries exhausted).
     */
    @Query("""
            SELECT e FROM EmailQueue e
            WHERE e.status = 'FAILED' AND e.retryCount >= e.maxRetries
            """)
    List<EmailQueue> findPermanentlyFailed();

    @Modifying
    @Query("UPDATE EmailQueue e SET e.status = :status WHERE e.id = :id")
    void updateStatus(@Param("id") Long id, @Param("status") EmailQueueStatus status);

    long countByStatus(EmailQueueStatus status);
}
