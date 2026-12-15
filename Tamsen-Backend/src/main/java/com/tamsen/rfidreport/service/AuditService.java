package com.tamsen.rfidreport.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tamsen.rfidreport.config.TenantContext;
import com.tamsen.rfidreport.model.AuditLog;
import com.tamsen.rfidreport.repository.AuditLogRepository;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Map;

/**
 * AuditService — FIXED: overloaded convenience methods accept explicit tenantId + userId.
 *
 * Root cause of "Expected 4 arguments but found 6":
 *   TenantService calls logCreate/logUpdate/logDelete with 6 args,
 *   but the old convenience methods only accepted 4.
 *
 * Fix applied:
 *   - Added overloads: logCreate(6), logUpdate(7), logDelete(6)
 *     that accept explicit (Long tenantId, Long userId) as last two params.
 *   - Original 4/5-arg versions kept for backward compatibility
 *     (they fall through to TenantContext for those values).
 *   - Core log() method now has an overload that accepts explicit tenantId + userId
 *     so the context values can be overridden (needed for MASTERADMIN creating a tenant
 *     where TenantContext.tenantId is null but the new tenant's id should be recorded).
 *
 * All methods remain @Async — never block the main request thread.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AuditService {

    private final AuditLogRepository auditLogRepository;
    private final ObjectMapper       objectMapper;

    // ─────────────────────────────────────────────────────────────
    // CORE LOG — reads tenantId/userId from TenantContext
    // ─────────────────────────────────────────────────────────────

    /**
     * Core log method — pulls tenantId and userId from TenantContext.
     * Used internally by the backward-compat 4-arg convenience methods.
     */
    @Async
    public void log(AuditLog.Action action,
                    String entityType,
                    Long entityId,
                    Object oldValue,
                    Object newValue,
                    String notes) {
        logInternal(action, entityType, entityId, oldValue, newValue, notes,
                TenantContext.getTenantId(), TenantContext.getUserId());
    }

    /**
     * Core log method — explicit tenantId and userId override TenantContext.
     * Used by the 6-arg convenience methods called from TenantService.
     *
     * This is important for cases like createTenant() where the MASTERADMIN caller
     * has tenantId=null in TenantContext, but we want to record the new tenant's id.
     */
    @Async
    public void log(AuditLog.Action action,
                    String entityType,
                    Long entityId,
                    Object oldValue,
                    Object newValue,
                    String notes,
                    Long tenantId,
                    Long userId) {
        logInternal(action, entityType, entityId, oldValue, newValue, notes, tenantId, userId);
    }

    // ─────────────────────────────────────────────────────────────
    // CONVENIENCE METHODS — 4-arg (backward compat, uses TenantContext)
    // ─────────────────────────────────────────────────────────────

    @Async
    public void logCreate(String entityType, Long entityId, Object newValue, String notes) {
        log(AuditLog.Action.CREATE, entityType, entityId, null, newValue, notes);
    }

    @Async
    public void logUpdate(String entityType, Long entityId,
                          Object oldValue, Object newValue, String notes) {
        log(AuditLog.Action.UPDATE, entityType, entityId, oldValue, newValue, notes);
    }

    @Async
    public void logDelete(String entityType, Long entityId, Object oldValue, String notes) {
        log(AuditLog.Action.DELETE, entityType, entityId, oldValue, null, notes);
    }

    // ─────────────────────────────────────────────────────────────
    // CONVENIENCE METHODS — 6-arg (explicit tenantId + userId)
    // These are the ones called from TenantService after the fix.
    // ─────────────────────────────────────────────────────────────

    /**
     * logCreate with explicit tenantId and userId.
     * Signature: logCreate(entityType, entityId, newValue, notes, tenantId, userId)
     */
    @Async
    public void logCreate(String entityType, Long entityId, Object newValue, String notes,
                          Long tenantId, Long userId) {
        log(AuditLog.Action.CREATE, entityType, entityId, null, newValue, notes,
                tenantId, userId);
    }

    /**
     * logUpdate with explicit tenantId and userId.
     * Signature: logUpdate(entityType, entityId, oldValue, newValue, notes, tenantId, userId)
     */
    @Async
    public void logUpdate(String entityType, Long entityId,
                          Object oldValue, Object newValue, String notes,
                          Long tenantId, Long userId) {
        log(AuditLog.Action.UPDATE, entityType, entityId, oldValue, newValue, notes,
                tenantId, userId);
    }

    /**
     * logDelete with explicit tenantId and userId.
     * Signature: logDelete(entityType, entityId, oldValue, notes, tenantId, userId)
     */
    @Async
    public void logDelete(String entityType, Long entityId, Object oldValue, String notes,
                          Long tenantId, Long userId) {
        log(AuditLog.Action.DELETE, entityType, entityId, oldValue, null, notes,
                tenantId, userId);
    }

    // ─────────────────────────────────────────────────────────────
    // SPECIAL-PURPOSE METHODS
    // ─────────────────────────────────────────────────────────────

    /**
     * Log a login event.
     * Called separately because TenantContext may not be fully set at login time.
     */
    @Async
    public void logLogin(Long userId, String username, Long tenantId, String notes) {
        try {
            AuditLog entry = AuditLog.builder()
                    .userId(userId)
                    .username(username)
                    .tenantId(tenantId)
                    .action(AuditLog.Action.LOGIN)
                    .entityType("USER")
                    .entityId(userId)
                    .ipAddress(resolveIpAddress())
                    .userAgent(resolveUserAgent())
                    .notes(notes)
                    .build();
            auditLogRepository.save(entry);
        } catch (Exception e) {
            log.error("AUDIT LOGIN FAILED: userId={} error={}", userId, e.getMessage());
        }
    }

    @Async
    public void logPermissionChange(Long roleId, String roleName,
                                    Object oldPerms, Object newPerms) {
        log(AuditLog.Action.PERMISSION_CHANGE, "ROLE", roleId, oldPerms, newPerms,
                "Permissions updated for role '" + roleName + "'");
    }

    // ─────────────────────────────────────────────────────────────
    // INTERNAL IMPLEMENTATION
    // ─────────────────────────────────────────────────────────────

    /**
     * Actual persistence logic, shared by all public methods.
     * Not @Async itself — callers are already @Async.
     */
    private void logInternal(AuditLog.Action action,
                             String entityType,
                             Long entityId,
                             Object oldValue,
                             Object newValue,
                             String notes,
                             Long tenantId,
                             Long userId) {
        try {
            AuditLog entry = AuditLog.builder()
                    .userId(userId)
                    .username(resolveUsername(userId))
                    .userType(TenantContext.getUserType())
                    .tenantId(tenantId)
                    .companyId(TenantContext.getCompanyId())
                    .action(action)
                    .entityType(entityType)
                    .entityId(entityId)
                    .oldValueJson(toJsonString(oldValue))   // String field (MariaDB-compatible)
                    .newValueJson(toJsonString(newValue))   // String field (MariaDB-compatible)
                    .ipAddress(resolveIpAddress())
                    .userAgent(resolveUserAgent())
                    .notes(notes)
                    .build();

            auditLogRepository.save(entry);

            log.debug("AUDIT [{}] {}/{} userId={} tenantId={} — {}",
                    action, entityType, entityId, userId, tenantId, notes);

        } catch (Exception e) {
            // NEVER let audit logging crash the main flow
            log.error("AUDIT LOG FAILED: action={} entity={}/{} error={}",
                    action, entityType, entityId, e.getMessage());
        }
    }

    // ─────────────────────────────────────────────────────────────
    // PRIVATE HELPERS
    // ─────────────────────────────────────────────────────────────

    /**
     * Convert any object to a JSON string for storage.
     * AuditLog stores String (oldValueJson/newValueJson) for MariaDB compatibility.
     */
    private String toJsonString(Object obj) {
        if (obj == null) return null;
        if (obj instanceof String s) return s;
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception e) {
            return "{\"value\":\"" + obj.toString().replace("\"", "'") + "\"}";
        }
    }

    /**
     * Resolve a display username. Prefers the explicit userId passed in;
     * falls back to TenantContext if null.
     */
    private String resolveUsername(Long userId) {
        try {
            Long uid = userId != null ? userId : TenantContext.getUserId();
            return uid != null ? "user-" + uid : "system";
        } catch (Exception e) {
            return "unknown";
        }
    }

    private String resolveIpAddress() {
        try {
            ServletRequestAttributes attrs =
                    (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
            if (attrs == null) return null;
            HttpServletRequest req = attrs.getRequest();
            String forwarded = req.getHeader("X-Forwarded-For");
            if (forwarded != null && !forwarded.isBlank())
                return forwarded.split(",")[0].trim();
            String realIp = req.getHeader("X-Real-IP");
            if (realIp != null && !realIp.isBlank()) return realIp;
            return req.getRemoteAddr();
        } catch (Exception e) {
            return null;
        }
    }

    private String resolveUserAgent() {
        try {
            ServletRequestAttributes attrs =
                    (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
            if (attrs == null) return null;
            String ua = attrs.getRequest().getHeader("User-Agent");
            return ua != null && ua.length() > 500 ? ua.substring(0, 500) : ua;
        } catch (Exception e) {
            return null;
        }
    }
}