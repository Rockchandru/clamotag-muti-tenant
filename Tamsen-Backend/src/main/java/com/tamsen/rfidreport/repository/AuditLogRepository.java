package com.tamsen.rfidreport.repository;
import com.tamsen.rfidreport.model.AuditLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {

    // All logs for a tenant (paginated)
    Page<AuditLog> findByTenantIdOrderByCreatedAtDesc(Long tenantId, Pageable pageable);

    // All logs for a specific entity (e.g. all changes to company id=17)
    Page<AuditLog> findByEntityTypeAndEntityIdOrderByCreatedAtDesc(
            String entityType, Long entityId, Pageable pageable);

    // All logs by a user
    Page<AuditLog> findByUserIdOrderByCreatedAtDesc(Long userId, Pageable pageable);

    // Filter by action type within a tenant
    Page<AuditLog> findByTenantIdAndActionOrderByCreatedAtDesc(
            Long tenantId, AuditLog.Action action, Pageable pageable);

    // Date range query for reporting
    @Query("SELECT a FROM AuditLog a WHERE a.tenantId = :tenantId "
            + "AND a.createdAt BETWEEN :from AND :to "
            + "ORDER BY a.createdAt DESC")
    Page<AuditLog> findByTenantIdAndDateRange(
            @Param("tenantId") Long tenantId,
            @Param("from")     LocalDateTime from,
            @Param("to")       LocalDateTime to,
            Pageable pageable);

    // MASTERADMIN: all logs globally (paginated)
    Page<AuditLog> findAllByOrderByCreatedAtDesc(Pageable pageable);

    // Count actions per entity type within a tenant (for dashboard)
    @Query("SELECT a.entityType, a.action, COUNT(a) FROM AuditLog a "
            + "WHERE a.tenantId = :tenantId "
            + "AND a.createdAt >= :since "
            + "GROUP BY a.entityType, a.action")
    List<Object[]> countActionsByEntityType(
            @Param("tenantId") Long tenantId,
            @Param("since")    LocalDateTime since);

    @Query("""
       SELECT a
       FROM AuditLog a
       WHERE a.createdAt BETWEEN :from AND :to
       ORDER BY a.createdAt DESC
       """)
    Page<AuditLog> findByDateRange(
            @Param("from") LocalDateTime from,
            @Param("to") LocalDateTime to,
            Pageable pageable);


    Page<AuditLog> findByCreatedAtBetweenOrderByCreatedAtDesc(
            LocalDateTime from,
            LocalDateTime to,
            Pageable pageable);
}