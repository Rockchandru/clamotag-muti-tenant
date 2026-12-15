package com.tamsen.rfidreport.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tamsen.rfidreport.dto.ApiResponse;
import com.tamsen.rfidreport.dto.AuditLogDTO;
import com.tamsen.rfidreport.model.AuditLog;
import com.tamsen.rfidreport.repository.AuditLogRepository;
import com.tamsen.rfidreport.config.TenantContext;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.*;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * AuditController — read-only audit trail access.
 *
 * Base URL: /api/audit
 *
 * FIX: Returns AuditLogDTO instead of raw AuditLog entity.
 *
 * ROOT CAUSE of frontend not showing data:
 *   The AuditLog entity stores old/new state in fields named
 *   oldValueJson and newValueJson (Strings, for MariaDB compatibility).
 *   The controller was returning the raw entity, so the JSON response had
 *   keys "oldValueJson" / "newValueJson".
 *   But the frontend AuditEntry interface reads "oldValue" / "newValue".
 *   Result: those fields were always undefined → "No before/after data recorded".
 *
 *   Additionally the JSON strings were never parsed back to objects,
 *   so JSON.stringify() in the detail modal always showed "undefined".
 *
 * FIX: Map entity → AuditLogDTO which:
 *   - renames oldValueJson → oldValue  (parsed back to Map)
 *   - renames newValueJson → newValue  (parsed back to Map)
 *   - keeps all other field names identical to the frontend interface
 */
@RestController
@RequestMapping("/api/audit")
@RequiredArgsConstructor
@Slf4j
public class AuditController {

    private final AuditLogRepository auditLogRepository;
    private final ObjectMapper       objectMapper;



    // ─────────────────────────────────────────────────────────────────
    // MAPPER
    // ─────────────────────────────────────────────────────────────────
    private AuditLogDTO toDTO(AuditLog a) {
        AuditLogDTO dto = new AuditLogDTO();
        dto.setId(a.getId());
        dto.setUserId(a.getUserId());
        dto.setUsername(a.getUsername());
        dto.setUserType(a.getUserType());
        dto.setTenantId(a.getTenantId());
        dto.setCompanyId(a.getCompanyId());
        dto.setAction(a.getAction() != null ? a.getAction().name() : null);
        dto.setEntityType(a.getEntityType());
        dto.setEntityId(a.getEntityId());
        dto.setIpAddress(a.getIpAddress());
        dto.setUserAgent(a.getUserAgent());
        dto.setNotes(a.getNotes());
        dto.setCreatedAt(a.getCreatedAt());

        // Parse JSON strings back to objects for the frontend
        dto.setOldValue(parseJson(a.getOldValueJson()));
        dto.setNewValue(parseJson(a.getNewValueJson()));

        return dto;
    }

    /**
     * Parse a stored JSON string back to a Map/Object.
     * If parsing fails, returns the raw string so the frontend still sees something.
     * Returns null if the stored value is null or blank.
     */
    @SuppressWarnings("unchecked")
    private Object parseJson(String json) {
        if (json == null || json.isBlank()) return null;
        try {
            return objectMapper.readValue(json, Map.class);
        } catch (Exception e) {
            // Not a JSON object — return raw string wrapped in a map
            return Map.of("value", json);
        }
    }

    // ─────────────────────────────────────────────────────────────────
    // ENDPOINTS
    // ─────────────────────────────────────────────────────────────────

    /**
     * GET /api/audit?page=0&size=20
     * MASTERADMIN → all logs globally.
     * SUPERADMIN  → own tenant only.
     */
    @GetMapping
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN')")
    public ResponseEntity<ApiResponse<Page<AuditLogDTO>>> getAuditLogs(
            @RequestParam(defaultValue = "0")  int page,
            @RequestParam(defaultValue = "20") int size) {

        Pageable pageable = PageRequest.of(page, size, Sort.by("createdAt").descending());

        Page<AuditLog> raw = TenantContext.isMasterAdmin()
                ? auditLogRepository.findAllByOrderByCreatedAtDesc(pageable)
                : auditLogRepository.findByTenantIdOrderByCreatedAtDesc(
                TenantContext.getTenantId(), pageable);

        Page<AuditLogDTO> result = raw.map(this::toDTO);

        log.debug("GET /audit page={} size={} totalElements={}",
                page, size, result.getTotalElements());

        return ResponseEntity.ok(ApiResponse.ok("Audit logs fetched", result));
    }

    /**
     * GET /api/audit/entity/{entityType}/{entityId}
     */
    @GetMapping("/entity/{entityType}/{entityId}")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN')")
    public ResponseEntity<ApiResponse<Page<AuditLogDTO>>> getEntityHistory(
            @PathVariable String entityType,
            @PathVariable Long   entityId,
            @RequestParam(defaultValue = "0")  int page,
            @RequestParam(defaultValue = "20") int size) {

        Pageable pageable = PageRequest.of(page, size, Sort.by("createdAt").descending());
        Page<AuditLogDTO> result = auditLogRepository
                .findByEntityTypeAndEntityIdOrderByCreatedAtDesc(
                        entityType.toUpperCase(), entityId, pageable)
                .map(this::toDTO);

        return ResponseEntity.ok(ApiResponse.ok("Entity history fetched", result));
    }

    /**
     * GET /api/audit/user/{userId}
     */
    @GetMapping("/user/{userId}")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN')")
    public ResponseEntity<ApiResponse<Page<AuditLogDTO>>> getUserAuditLog(
            @PathVariable Long userId,
            @RequestParam(defaultValue = "0")  int page,
            @RequestParam(defaultValue = "20") int size) {

        Pageable pageable = PageRequest.of(page, size, Sort.by("createdAt").descending());
        Page<AuditLogDTO> result = auditLogRepository
                .findByUserIdOrderByCreatedAtDesc(userId, pageable)
                .map(this::toDTO);

        return ResponseEntity.ok(ApiResponse.ok("User audit log fetched", result));
    }

    /**
     * GET /api/audit/range?from=2026-05-01T00:00:00&to=2026-05-31T23:59:59
     */
    @GetMapping("/range")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN')")
    public ResponseEntity<ApiResponse<Page<AuditLogDTO>>> getByDateRange(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to,
            @RequestParam(defaultValue = "0")  int page,
            @RequestParam(defaultValue = "20") int size) {

        Pageable pageable = PageRequest.of(page, size, Sort.by("createdAt").descending());

        Page<AuditLog> raw;
        if (TenantContext.isMasterAdmin()) {
            raw = auditLogRepository.findByCreatedAtBetweenOrderByCreatedAtDesc(
                    from, to, pageable);
        } else {
            raw = auditLogRepository.findByTenantIdAndDateRange(
                    TenantContext.getTenantId(), from, to, pageable);
        }

        return ResponseEntity.ok(
                ApiResponse.ok("Audit logs fetched", raw.map(this::toDTO))
        );
    }
}