// ================================================================
// FILE: controller/AuthController.java
// ================================================================
package com.tamsen.rfidreport.controller;

import com.tamsen.rfidreport.config.JwtUtil;
import com.tamsen.rfidreport.config.TenantContext;
import com.tamsen.rfidreport.dto.*;
import com.tamsen.rfidreport.exception.CustomMessageException;
import com.tamsen.rfidreport.model.*;
import com.tamsen.rfidreport.repository.*;
import com.tamsen.rfidreport.service.AuthService;
import com.tamsen.rfidreport.service.RefreshTokenService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
@Slf4j
public class AuthController {

    private final AuthService               authService;
    private final JwtUtil                   jwtUtil;
    private final UserRepository            userRepository;
    private final RoleRepository            roleRepository;
    private final RefreshTokenRepository    refreshTokenRepository;
    private final TenantRepository          tenantRepository;
    private final RefreshTokenService refreshTokenService;

    // ── LOGIN ─────────────────────────────────────────────────────────
    /**
     * POST /api/auth/login
     * PUBLIC — handles MASTERADMIN, SUPERADMIN, USER
     *
     * Body: { username, password, clientCode, selectedRoleId? }
     */
    @PostMapping("/login")
    public ResponseEntity<ApiResponse<LoginResponse>> login(
            @RequestBody LoginRequest req,
            HttpServletRequest httpReq) {

        String userAgent = httpReq.getHeader("User-Agent");
        LoginResponse resp = authService.login(req, userAgent);

        if (resp == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error("Invalid username or password"));
        }

        // Multi-role selection prompt — return 200 with role list
        if (resp.getAccessToken() == null && resp.getRoles() != null && !resp.getRoles().isEmpty()) {
            return ResponseEntity.ok(ApiResponse.ok("Select role to continue", resp));
        }

        return ResponseEntity.ok(ApiResponse.ok("Login successful", resp));
    }

/*

    @PostMapping(value = "/generateToken", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ResponseEntity<?> getToken(
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestParam("grant_type") String grantType) {


        if (!"client_credentials".equals(grantType)) {
            return ResponseEntity.badRequest().body(Map.of(
                    "error", "unsupported_grant_type"
            ));
        }


        if (authHeader == null || !authHeader.startsWith("Basic ")) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of(
                    "error", "invalid_client"
            ));
        }

        String base64Credentials = authHeader.substring(6);
        String decoded = new String(Base64.getDecoder().decode(base64Credentials));
        String[] values = decoded.split(":", 2);

        if (values.length != 2) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of(
                    "error", "invalid_client"
            ));
        }

        String clientId = values[0];
        String clientSecret = values[1];
        log.info("{} {}",clientId,clientSecret);

        String token = authService.generateToken(clientId, clientSecret);

        return ResponseEntity.ok(Map.of(
                "access_token", token,
                "issue_at",new Date(),
                "token_type", "Bearer",
                "expires_in", 900000
        ));

    }

*/









    // ── REFRESH TOKEN ─────────────────────────────────────────────────
    /**
     * POST /api/auth/refresh-token
     * PUBLIC — exchanges refresh token for a new access token
     *
     * Body: { refreshToken }
     *//*
    @PostMapping("/refresh-token")
    public ResponseEntity<ApiResponse<Map<String, Object>>> refreshToken(
            @RequestBody Map<String, String> body) {

        String refreshToken = body.get("refreshToken");
        if (refreshToken == null || refreshToken.isBlank()) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error("Refresh token is required"));
        }

        if (!jwtUtil.validateToken(refreshToken)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error("Invalid or expired refresh token"));
        }

        Optional<RefreshToken> stored = refreshTokenRepository.findByToken(refreshToken);
        if (stored.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error("Refresh token not found"));
        }

        User user = stored.get().getUser();
        if (user == null || !User.Status.ACTIVE.equals(user.getStatus())) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error("User account is inactive"));
        }

        List<Role> roles = authService.getRolesForUser(user.getId());
        List<String> roleNames = roles.stream().map(Role::getRoleName).toList();
        List<String> permissions = new ArrayList<>();

        String newAccessToken;
        User.UserType userType = user.getUserType();

        switch (userType) {
            case MASTERADMIN -> newAccessToken =
                    jwtUtil.generateMasterAdminToken(user.getId(), user.getUsername());
            case SUPERADMIN -> {
                String tenantCode = user.getTenant() != null ? user.getTenant().getTenantCode() : null;
                String clientCode = user.getTenant() != null ? user.getTenant().getClientCode() : null;
                Long tenantId = user.getTenantId();
                newAccessToken = jwtUtil.generateSuperAdminToken(
                        user.getId(), user.getUsername(), tenantId, tenantCode,
                        clientCode, user.getSelectedRoleId(), permissions);
            }
            default -> {
                Long tenantId = user.getTenantId();
                String tenantCode = user.getTenant() != null ? user.getTenant().getTenantCode() : null;
                newAccessToken = jwtUtil.generateUserToken(
                        user.getId(), user.getUsername(), roleNames,
                        tenantId, tenantCode, user.getClientCode(),
                        user.getSelectedRoleId(), permissions);
            }
        }

        Map<String, Object> result = new HashMap<>();
        result.put("accessToken",  newAccessToken);
        result.put("tokenType",    "Bearer");
        result.put("expiresIn",    jwtUtil.getAccessTokenExpiryMillis() / 1000);

        return ResponseEntity.ok(ApiResponse.ok("Token refreshed", result));
    }
*/
    // update the refresh token for the new implementaton for work the update the dp correctly

    /**
     * POST /api/auth/refresh-token
     *
     * Exchanges a valid refresh token for a new access token.
     * FIXED version — validates DB expiry + revocation, not just JWT sig.
     *
     * Request: { "refreshToken": "eyJ..." }
     *
     * Response 200:
     * { "accessToken": "eyJ...", "tokenType": "Bearer", "expiresIn": 900 }
     *
     * Response 401:
     *   TOKEN-401 — invalid/expired/revoked token → must login again
     */
    @PostMapping("/refresh-token")
    public ResponseEntity<ApiResponse<Map<String, Object>>> refreshToken(
            @RequestBody Map<String, String> body) {

        String token = body.get("refreshToken");
        if (token == null || token.isBlank()) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error("refreshToken is required"));
        }

        // Full validation: JWT sig + DB exists + not revoked + not expired + user active
        User user = refreshTokenService.validateAndUse(token);

        List<Role>   roles       = authService.getRolesForUser(user.getId());
        List<String> permissions = new ArrayList<>();
        List<String> roleNames   = roles.stream().map(Role::getRoleName).toList();

        String newAccessToken;
        User.UserType userType = user.getUserType();

        switch (userType) {
            case MASTERADMIN ->
                    newAccessToken = jwtUtil.generateMasterAdminToken(user.getId(), user.getUsername());
            case SUPERADMIN -> {
                String tenantCode = user.getTenant() != null ? user.getTenant().getTenantCode() : null;
                String clientCode = user.getTenant() != null ? user.getTenant().getClientCode()  : null;
                newAccessToken = jwtUtil.generateSuperAdminToken(
                        user.getId(), user.getUsername(),
                        user.getTenantId(), tenantCode, clientCode,
                        user.getSelectedRoleId(), permissions);
            }
            default -> {
                newAccessToken = jwtUtil.generateUserToken(
                        user.getId(), user.getUsername(), roleNames,
                        user.getTenantId(),
                        user.getTenant() != null ? user.getTenant().getTenantCode() : null,
                        user.getClientCode(),
                        user.getCompanyId(),
                        user.getCompany() != null ? user.getCompany().getCompanyCode() : null,
                        user.getBranch_id(),
                        user.getRegionId(),
                        user.getSelectedRoleId(), permissions);
            }
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("accessToken",  newAccessToken);
        result.put("tokenType",    "Bearer");
        result.put("expiresIn",    jwtUtil.getAccessTokenExpiryMillis() / 1000);

        return ResponseEntity.ok(ApiResponse.ok("Token refreshed", result));
    }

// ── Step 3: REPLACE existing logout() method ─────────────────────────

    /**
     * POST /api/auth/logout
     * Revokes the provided refresh token (current device logout).
     *
     * Request: { "refreshToken": "eyJ..." }
     * Response 200: logged out
     */
    @PostMapping("/logout")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<ApiResponse<Void>> logout(
            @RequestBody Map<String, String> body) {

        String token = body.get("refreshToken");
        if (token != null && !token.isBlank()) {
            refreshTokenService.revokeToken(token);
        }
        return ResponseEntity.ok(ApiResponse.ok("Logged out successfully", null));
    }

// ── Step 4: ADD new logout-all endpoint ──────────────────────────────

    /**
     * POST /api/auth/logout-all
     * Revokes ALL refresh tokens for the current user (logout from all devices).
     * Use when password is changed or security breach suspected.
     *
     * No request body needed (uses JWT to identify user).
     * Response 200: all sessions terminated
     */
    @PostMapping("/logout-all")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<ApiResponse<Void>> logoutAll() {
        Long userId = TenantContext.getUserId();
        if (userId == null)
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error("Session not found"));
        refreshTokenService.revokeAllForUser(userId, "User requested logout from all devices");
        return ResponseEntity.ok(ApiResponse.ok("All sessions terminated", null));
    }

// ── Step 5: ADD sessions endpoint ────────────────────────────────────

    /**
     * GET /api/auth/sessions
     * Returns active sessions (devices) for the current user.
     * Useful for "Where am I logged in?" feature.
     *
     * Response 200:
     * [
     *   { "deviceInfo": "Mozilla/5.0...", "lastUsedAt": "2026-05-29T18:14:18",
     *     "createdAt": "2026-05-29T17:14:00", "expiresAt": "2026-06-05T17:14:00" }
     * ]
     */
    @GetMapping("/sessions")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> getActiveSessions() {
        Long userId = TenantContext.getUserId();
        if (userId == null)
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error("Session not found"));
        List<Map<String, Object>> sessions = refreshTokenService.getActiveSessions(userId);
        return ResponseEntity.ok(ApiResponse.ok("Active sessions fetched", sessions));
    }
    // ── REGISTER ──────────────────────────────────────────────────────
    /**
     * POST /api/auth/register
     * MASTERADMIN / SUPERADMIN — creates a new USER account
     */
    @PostMapping("/register")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN')")
    public ResponseEntity<ApiResponse<Map<String, Object>>> register(
            @Valid @RequestBody RegisterRequest req) {

        User user = authService.registerUser(req);
        Map<String, Object> result = new HashMap<>();
        result.put("userId",   user.getId());
        result.put("username", user.getUsername());
        result.put("message",  "User registered successfully");
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("User registered successfully", result));
    }

    // ── ROLE LIST ─────────────────────────────────────────────────────
    /**
     * GET /api/auth/Allrole   — legacy endpoint alias
     * GET /api/auth/roles     — current endpoint
     * MASTERADMIN / SUPERADMIN / ADMIN
     */
    @GetMapping({"/Allrole", "/roles"})
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN','ADMIN')")
    public ResponseEntity<ApiResponse<List<RoleResponse>>> getAllRoles() {
        List<RoleResponse> roles = authService.getAllRoles();
        return ResponseEntity.ok(ApiResponse.ok("Roles fetched", roles));
    }

    /**
     * GET /api/auth/roles/{id}
     */
    @GetMapping("/roles/{id}")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN','ADMIN')")
    public ResponseEntity<ApiResponse<RoleResponse>> getRoleById(@PathVariable Long id) {
        // Fetched via repository directly; service covers name-based lookup
        return roleRepository.findById(id)
                .map(r -> ResponseEntity.ok(ApiResponse.ok("Role fetched",
                        RoleResponse.builder()
                                .id(r.getId()).roleName(r.getRoleName())
                                .description(r.getDescription()).status(r.getStatus())
                                .createdDate(r.getCreatedDate()).tenantId(r.getTenantId())
                                .isSystemRole(r.getIsSystemRole()).build())))
                .orElse(ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(ApiResponse.error("Role not found")));
    }

    // ── ROLE CRUD ─────────────────────────────────────────────────────
    /**
     * POST /api/auth/createRole
     */
    @PostMapping("/createRole")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN')")
    public ResponseEntity<ApiResponse<RoleResponse>> createRole(
            @RequestBody RoleRequest req) {
        RoleResponse created = authService.createRole(req);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Role created successfully", created));
    }

    /**
     * PUT /api/auth/roles/{id}
     */
    @PutMapping("/roles/{id}")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN')")
    public ResponseEntity<ApiResponse<RoleResponse>> updateRole(
            @PathVariable Long id,
            @RequestBody RoleRequest req) {
        RoleResponse updated = authService.updateRole(id, req);
        return ResponseEntity.ok(ApiResponse.ok("Role updated", updated));
    }

    /**
     * DELETE /api/auth/roles/{id}  — soft delete (sets status=Inactive)
     */
    @DeleteMapping("/roles/{id}")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN')")
    public ResponseEntity<ApiResponse<Void>> deleteRole(@PathVariable Long id) {
        authService.softDeleteRole(id);
        return ResponseEntity.ok(ApiResponse.ok("Role deactivated", null));
    }

    /**
     * PUT /api/auth/roles/{id}/status
     * Body: { "status": "Active" | "Inactive" }
     */
    @PutMapping("/roles/{id}/status")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN')")
    public ResponseEntity<ApiResponse<Void>> updateRoleStatus(
            @PathVariable Long id,
            @RequestBody Map<String, String> body) {
        String status = body.get("status");
        if (status == null || status.isBlank())
            return ResponseEntity.badRequest().body(ApiResponse.error("Status is required"));
        authService.updateRoleStatus(id, status);
        return ResponseEntity.ok(ApiResponse.ok("Role status updated", null));
    }

    /**
     * PATCH /api/auth/roles/{id}/restore
     */
    @PatchMapping("/roles/{id}/restore")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN')")
    public ResponseEntity<ApiResponse<RoleResponse>> restoreRole(@PathVariable Long id) {
        RoleResponse restored = authService.restoreRole(id);
        return ResponseEntity.ok(ApiResponse.ok("Role restored", restored));
    }

    /**
     * DELETE /api/auth/roles/{id}/hard  — permanent delete, MASTERADMIN only
     */
    @DeleteMapping("/roles/{id}/hard")
    @PreAuthorize("hasRole('MASTERADMIN')")
    public ResponseEntity<ApiResponse<Void>> hardDeleteRole(@PathVariable Long id) {
        authService.hardDeleteRole(id);
        return ResponseEntity.ok(ApiResponse.ok("Role permanently deleted", null));
    }

    // ── PERMISSIONS FOR ROLE ──────────────────────────────────────────
    /**
     * GET /api/auth/roles/{roleId}/permissions
     * Returns all modules with per-permission assignment status for given role
     */
    @GetMapping("/roles/{roleId}/permissions")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN')")
    public ResponseEntity<ApiResponse<List<ModulePermissionsResponseDTO>>> getPermissionsForRole(
            @PathVariable Long roleId) {
        List<ModulePermissionsResponseDTO> data = authService.getPermissionsForRole(roleId);
        return ResponseEntity.ok(ApiResponse.ok("Permissions fetched", data));
    }

    /**
     * POST /api/auth/roles/{roleId}/permissions
     * Save / update permission assignments for a role
     */
    @PostMapping("/roles/{roleId}/permissions")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN')")
    public ResponseEntity<ApiResponse<Void>> savePermissionsForRole(
            @PathVariable Long roleId,
            @RequestBody List<ModulePermissionsUpdateDTO> updates) {
        authService.savePermissionsForRole(roleId, updates);
        return ResponseEntity.ok(ApiResponse.ok("Permissions saved", null));
    }

    // ── USER PREFERENCES ─────────────────────────────────────────────
    /**
     * PUT /api/auth/preferences/{userId}
     * Body: { selectedRoleId?, hideScreen? }
     */
    @PutMapping("/preferences/{userId}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<ApiResponse<Map<String, Object>>> updatePreferences(
            @PathVariable Long userId,
            @RequestBody Map<String, Object> body) {

        // Users can only update their own preferences unless admin
        Long callerId = TenantContext.getUserId();
        if (!TenantContext.isMasterAdmin() && !TenantContext.isTenantSuperAdmin()
                && callerId != null && !callerId.equals(userId)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(ApiResponse.error("Cannot update another user's preferences"));
        }

        Integer selectedRoleId = body.get("selectedRoleId") != null
                ? ((Number) body.get("selectedRoleId")).intValue() : null;
        Boolean hideScreen = body.get("hideScreen") != null
                ? (Boolean) body.get("hideScreen") : null;

        authService.updatePreferences(userId, selectedRoleId, hideScreen);
        Map<String, Object> result = new HashMap<>();
        result.put("userId", userId);
        result.put("message", "Preferences updated");
        return ResponseEntity.ok(ApiResponse.ok("Preferences updated", result));
    }

//    // ── LOGOUT ────────────────────────────────────────────────────────
//    /**
//     * POST /api/auth/logout
//     * Invalidates the refresh token for the current session
//     */
//    @PostMapping("/logout")
//    @PreAuthorize("isAuthenticated()")
//    public ResponseEntity<ApiResponse<Void>> logout(@RequestBody Map<String, String> body) {
//        String refreshToken = body.get("refreshToken");
//        if (refreshToken != null && !refreshToken.isBlank()) {
//            refreshTokenRepository.deleteByToken(refreshToken);
//        }
//        return ResponseEntity.ok(ApiResponse.ok("Logged out successfully", null));
//    }



    // ══════════════════════════════════════════════════════════════════════════
    // 1. HOSPITAL DROPDOWN  (PUBLIC — called before login)
    //    GET /api/auth/clients
    //    Returns list of active tenants for the login page dropdown.
    //    SecurityConfig already has: .requestMatchers(GET, "/api/auth/clients").permitAll()
    // ══════════════════════════════════════════════════════════════════════════
    @GetMapping("/clients")
    public ResponseEntity<List<Map<String, Object>>> getClients() {
        List<Map<String, Object>> result = tenantRepository.findAllActive()
                .stream()
                .map(t -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id",           t.getId());
                    m.put("tenantCode",   t.getTenantCode());
                    m.put("hospitalName", t.getHospitalName());
                    m.put("clientCode",   t.getClientCode());
                    m.put("status",       t.getStatus() != null ? t.getStatus().name() : "ACTIVE");
                    return m;
                })
                .collect(Collectors.toList());
        return ResponseEntity.ok(result);
    }



    @GetMapping("/validate")
    public ResponseEntity<?> validateToken(@RequestHeader("Authorization") String authHeader) {
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            return ResponseEntity.badRequest().body("Missing or invalid Authorization header");
        }

        String token = authHeader.substring(7); // Remove "Bearer "

        boolean isValid = jwtUtil.validateToken(token);
        if (!isValid) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body("Invalid token");
        }

        Long userId = jwtUtil.getUserId(token);
        String roles = jwtUtil.getRoles(token);
        Integer selectedRoleId = jwtUtil.getSelectedRoleIdFromToken(token);
        Map<String, Object> response = new HashMap<>();
        response.put("userId", userId);
        response.put("roles", roles);
        response.put("selectedRoleId", selectedRoleId);
        response.put("valid", true);

        return ResponseEntity.ok(response);
    }




    @PostMapping(value = "/generateToken", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ResponseEntity<?> getToken(
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestParam("grant_type") String grantType) {


        if (!"client_credentials".equals(grantType)) {
            return ResponseEntity.badRequest().body(Map.of(
                    "error", "unsupported_grant_type"
            ));
        }


        if (authHeader == null || !authHeader.startsWith("Basic ")) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of(
                    "error", "invalid_client"
            ));
        }

        String base64Credentials = authHeader.substring(6);
        String decoded = new String(Base64.getDecoder().decode(base64Credentials));
        String[] values = decoded.split(":", 2);

        if (values.length != 2) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of(
                    "error", "invalid_client"
            ));
        }

        String clientId = values[0];
        String clientSecret = values[1];
        log.info("{} {}",clientId,clientSecret);

        String token = authService.generateToken(clientId, clientSecret);

        return ResponseEntity.ok(Map.of(
                "access_token", token,
                "issue_at",new Date(),
                "token_type", "Bearer",
                "expires_in", 900000
        ));

    }

}
















