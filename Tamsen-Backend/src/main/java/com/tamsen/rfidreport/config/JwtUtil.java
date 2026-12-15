// ================================================================
// FILE: config/JwtUtil.java  — FINAL
// ================================================================
package com.tamsen.rfidreport.config;

import io.jsonwebtoken.*;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.util.*;
import java.util.stream.Collectors;



/**
 * JwtUtil — FINAL complete version.
 *
 * Fixes applied:
 *  FIX #2  — branchId added to BRANCH_MANAGER and USER tokens
 *  FIX #6  — userType embedded in token for role hierarchy validation
 *
 * JWT claim layout per userType:
 *
 *  MASTERADMIN    : userId, username, userType, isMasterAdmin=true
 *  SUPERADMIN     : + tenantId, tenantCode, clientCode
 *  COMPANY_ADMIN  : + companyId, companyCode
 *  BRANCH_MANAGER : + companyId, companyCode, branchId   ← FIX #2
 *  USER/STAFF     : + companyId, companyCode, branchId (nullable)
 */
@Component
public class JwtUtil {

    private final SecretKey secretKey;
    private final long      accessTokenExpiryMs;

    public JwtUtil(@Value("${jwt.secret}") String secret,
                   @Value("${jwt.expirationMs}") long expirationMs) {
        this.secretKey           = Keys.hmacShaKeyFor(secret.getBytes());
        this.accessTokenExpiryMs = expirationMs;
    }

    // ─────────────────────────────────────────────────────────────────
    // Token generation
    // ─────────────────────────────────────────────────────────────────

    public String generateMasterAdminToken(Long userId, String username) {
        Map<String, Object> c = new HashMap<>();
        c.put("userId",       userId);
        c.put("username",     username);
        c.put("userType",     "MASTERADMIN");
        c.put("roles",        List.of("MASTERADMIN"));
        c.put("clientCode",   "MASTER");
        c.put("isSuperAdmin", true);
        c.put("isMasterAdmin",true);
        return build(c, username, accessTokenExpiryMs);
    }

    public String generateSuperAdminToken(Long userId, String username,
                                          Long tenantId, String tenantCode, String clientCode,
                                          Integer selectedRoleId, List<String> permissions) {
        Map<String, Object> c = new HashMap<>();
        c.put("userId",       userId);
        c.put("username",     username);
        c.put("userType",     "SUPERADMIN");
        c.put("roles",        List.of("SUPERADMIN"));
        c.put("tenantId",     tenantId);
        c.put("tenantCode",   tenantCode);
        c.put("clientCode",   clientCode);
        c.put("isSuperAdmin", true);
        c.put("isMasterAdmin",false);
        if (selectedRoleId != null) c.put("selectedRoleId", selectedRoleId);
        if (permissions    != null) c.put("permissions",    permissions);
        return build(c, username, accessTokenExpiryMs);
    }

    public String generateCompanyAdminToken(Long userId, String username,
                                            Long tenantId, String tenantCode, String clientCode,
                                            Long companyId, String companyCode,   Long regionId,
                                            Integer selectedRoleId, List<String> permissions) {
        Map<String, Object> c = new HashMap<>();
        c.put("userId",       userId);
        c.put("username",     username);
        c.put("userType",     "COMPANY_ADMIN");
        c.put("roles",        List.of("COMPANY_ADMIN"));
        c.put("tenantId",     tenantId);
        c.put("tenantCode",   tenantCode);
        c.put("clientCode",   clientCode);
        c.put("companyId",    companyId);
        c.put("companyCode",  companyCode);
        c.put("isSuperAdmin", false);
        c.put("isMasterAdmin",false);
        if (selectedRoleId != null) c.put("selectedRoleId", selectedRoleId);
        if (permissions    != null) c.put("permissions",    permissions);
        // In generateCompanyAdminToken() and generateUserToken(), add:
        if (regionId != null) c.put("regionId", regionId);
        return build(c, username, accessTokenExpiryMs);
    }

    /**
     * FIX #2: BRANCH_MANAGER token now includes branchId.
     */
    public String generateBranchManagerToken(Long userId, String username,
                                             Long tenantId, String tenantCode, String clientCode,
                                             Long companyId, String companyCode,
                                             Long branchId,
                                             Integer selectedRoleId, List<String> permissions) {
        Map<String, Object> c = new HashMap<>();
        c.put("userId",       userId);
        c.put("username",     username);
        c.put("userType",     "BRANCH_MANAGER");
        c.put("roles",        List.of("BRANCH_MANAGER"));
        c.put("tenantId",     tenantId);
        c.put("tenantCode",   tenantCode);
        c.put("clientCode",   clientCode);
        c.put("companyId",    companyId);
        c.put("companyCode",  companyCode);
        c.put("isSuperAdmin", false);
        c.put("isMasterAdmin",false);
        if (branchId       != null) c.put("branchId",      branchId);    // FIX #2
        if (selectedRoleId != null) c.put("selectedRoleId", selectedRoleId);
        if (permissions    != null) c.put("permissions",    permissions);
        return build(c, username, accessTokenExpiryMs);
    }

    /** Regular USER token — backward compatible (no branchId) */
    public String generateUserToken(Long userId, String username,
                                    List<String> roleNames, Long tenantId, String tenantCode,
                                    String clientCode, Integer selectedRoleId,
                                    List<String> permissions) {
        return generateUserToken(userId, username, roleNames, tenantId, tenantCode,
                clientCode, null, null, null, null,selectedRoleId, permissions);
    }

    /** Regular USER token — full with companyId + optional branchId */
    public String generateUserToken(Long userId, String username,
                                    List<String> roleNames, Long tenantId, String tenantCode,
                                    String clientCode, Long companyId, String companyCode,
                                    Long branchId,   Long regionId,
                                    Integer selectedRoleId, List<String> permissions) {
        Map<String, Object> c = new HashMap<>();
        c.put("userId",       userId);
        c.put("username",     username);
        c.put("userType",     "USER");
        c.put("roles",        roleNames);
        c.put("tenantId",     tenantId);
        c.put("tenantCode",   tenantCode);
        c.put("clientCode",   clientCode);
        c.put("isSuperAdmin", false);
        c.put("isMasterAdmin",false);
        if (companyId      != null) c.put("companyId",    companyId);
        if (companyCode    != null) c.put("companyCode",  companyCode);
        if (branchId       != null) c.put("branchId",     branchId);     // FIX #2
        if (selectedRoleId != null) c.put("selectedRoleId", selectedRoleId);
        if (permissions    != null) c.put("permissions",    permissions);
        if (regionId != null) c.put("regionId", regionId);

        return build(c, username, accessTokenExpiryMs);
    }

    public String generateRefreshToken(Long userId, String subject) {
        Map<String, Object> c = new HashMap<>();
        c.put("userId",    userId);
        c.put("tokenType", "refresh");
        return build(c, subject, 7L * 24 * 60 * 60 * 1000);
    }

    /** Legacy single-role — kept for refresh-token endpoint */
    public String generateToken(Long userId, String username, String roleName,
                                String clientCode, Integer selectedRoleId) {
        Map<String, Object> c = new HashMap<>();
        c.put("userId",      userId);
        c.put("username",    username);
        c.put("roles",       roleName);
        c.put("client_code", clientCode);
        c.put("clientCode",  clientCode);
        if (selectedRoleId != null) c.put("selectedRoleId", selectedRoleId);
        return build(c, username, accessTokenExpiryMs);
    }

    private String build(Map<String, Object> claims, String subject, long expiryMs) {
        Date now    = new Date();
        Date expiry = new Date(now.getTime() + expiryMs);
        // RBAC-007: unique jti makes every token collision-safe (concurrent logins no
        // longer produce byte-identical tokens that violate refresh_tokens.token UNIQUE).
        return Jwts.builder()
                .setClaims(claims)
                .setSubject(subject)
                .setId(UUID.randomUUID().toString())
                .setIssuedAt(now)
                .setExpiration(expiry)
                .signWith(secretKey, SignatureAlgorithm.HS256)
                .compact();
    }

    // ─────────────────────────────────────────────────────────────────
    // Token parsing
    // ─────────────────────────────────────────────────────────────────

    public Claims getClaims(String token) {
        return Jwts.parserBuilder()
                .setSigningKey(secretKey)
                .setAllowedClockSkewSeconds(60)
                .build()
                .parseClaimsJws(token)
                .getBody();
    }

    public boolean validateToken(String token) {
        try { getClaims(token); return true; }
        catch (JwtException | IllegalArgumentException e) { return false; }
    }

    public String getUserType(String token) {
        Object v = getClaims(token).get("userType");
        return v == null ? "USER" : v.toString();
    }

    public boolean isMasterAdmin(String token) {
        return Boolean.parseBoolean(String.valueOf(getClaims(token).get("isMasterAdmin")));
    }

    public boolean isSuperAdmin(String token) {
        return Boolean.parseBoolean(String.valueOf(getClaims(token).get("isSuperAdmin")));
    }

    public Long getUserId(String token) {
        Object raw = getClaims(token).get("userId");
        if (raw == null) return null;
        if (raw instanceof Number) return ((Number) raw).longValue();
        try { return Long.valueOf(String.valueOf(raw)); } catch (Exception e) { return null; }
    }

    public Long getTenantIdFromToken(String token) {
        Object v = getClaims(token).get("tenantId");
        return v != null ? ((Number) v).longValue() : null;
    }

    public Long getCompanyIdFromToken(String token) {
        Object v = getClaims(token).get("companyId");
        return v != null ? ((Number) v).longValue() : null;
    }

    /** FIX #2: extract branchId from token */
    public Long getBranchIdFromToken(String token) {
        Object v = getClaims(token).get("branchId");
        return v != null ? ((Number) v).longValue() : null;
    }

    public String getCompanyCodeFromToken(String token) {
        Object v = getClaims(token).get("companyCode");
        return v == null ? null : String.valueOf(v);
    }

    public String getClientCode(String token) {
        Claims c = getClaims(token);
        Object v = c.get("clientCode");
        if (v == null) v = c.get("client_code");
        return v == null ? null : String.valueOf(v);
    }

    public String getRoles(String token) {
        Object raw = getClaims(token).get("roles");
        if (raw == null) return null;
        if (raw instanceof String) return (String) raw;
        if (raw instanceof Collection)
            return ((Collection<?>) raw).stream().map(Object::toString).collect(Collectors.joining(","));
        return raw.toString();
    }

    public Integer getSelectedRoleIdFromToken(String token) {
        Object raw = getClaims(token).get("selectedRoleId");
        if (raw == null) return null;
        if (raw instanceof Number) return ((Number) raw).intValue();
        try { return Integer.valueOf(String.valueOf(raw)); } catch (Exception e) { return null; }
    }

    public String getSubject(String token)    { return getClaims(token).getSubject(); }
    public Date   getExpiration(String token) { return getClaims(token).getExpiration(); }
    public long   getAccessTokenExpiryMillis(){ return accessTokenExpiryMs; }
    public SecretKey getSecretKey()           { return secretKey; }

    public String getClaim(String token, String key) {
        Object v = getClaims(token).get(key);
        return v == null ? null : String.valueOf(v);
    }

    public Map<String, Object> parseClaimsAsMap(String token) {
        Claims c = getClaims(token);
        Map<String, Object> map = new HashMap<>(c);
        map.putIfAbsent("sub", c.getSubject());
        return map;
    }


    // Add extraction method:
    public Long getRegionIdFromToken(String token) {
        Object v = getClaims(token).get("regionId");
        return v != null ? ((Number) v).longValue() : null;
    }
}










/*  // recent code backup
package com.tamsen.rfidreport.config;

import io.jsonwebtoken.*;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.util.*;
import java.util.stream.Collectors;

@Component
public class JwtUtil {

    private final SecretKey secretKey;
    private final long      accessTokenExpiryMs;

    public JwtUtil(@Value("${jwt.secret}") String secret,
                   @Value("${jwt.expirationMs}") long expirationMs) {
        this.secretKey           = Keys.hmacShaKeyFor(secret.getBytes());
        this.accessTokenExpiryMs = expirationMs;
    }

    // ── Token generation ─────────────────────────────────────────────

    */
/** MASTERADMIN token — no tenantId *//*

    public String generateMasterAdminToken(Long userId, String username) {
        Map<String, Object> c = new HashMap<>();
        c.put("userId",       userId);
        c.put("username",     username);
        c.put("userType",     "MASTERADMIN");
        c.put("roles",        List.of("MASTERADMIN"));
        c.put("isSuperAdmin", true);
        c.put("isMasterAdmin",true);
        return build(c, username, accessTokenExpiryMs);
    }

    */
/** SUPERADMIN token — includes tenantId + clientCode *//*

    public String generateSuperAdminToken(Long userId, String username,
                                          Long tenantId, String tenantCode, String clientCode,
                                          Integer selectedRoleId, List<String> permissions) {
        Map<String, Object> c = new HashMap<>();
        c.put("userId",       userId);
        c.put("username",     username);
        c.put("userType",     "SUPERADMIN");
        c.put("roles",        List.of("SUPERADMIN"));
        c.put("tenantId",     tenantId);
        c.put("tenantCode",   tenantCode);
        c.put("clientCode",   clientCode);
        c.put("isSuperAdmin", true);
        c.put("isMasterAdmin",false);
        if (selectedRoleId != null) c.put("selectedRoleId", selectedRoleId);
        if (permissions    != null) c.put("permissions",    permissions);
        return build(c, username, accessTokenExpiryMs);
    }

    */
/** Regular USER token *//*

    public String generateUserToken(Long userId, String username,
                                    List<String> roleNames, Long tenantId, String tenantCode,
                                    String clientCode, Integer selectedRoleId, List<String> permissions) {
        Map<String, Object> c = new HashMap<>();
        c.put("userId",       userId);
        c.put("username",     username);
        c.put("userType",     "USER");
        c.put("roles",        roleNames);
        c.put("tenantId",     tenantId);
        c.put("tenantCode",   tenantCode);
        c.put("clientCode",   clientCode);
        c.put("isSuperAdmin", false);
        c.put("isMasterAdmin",false);
        if (selectedRoleId != null) c.put("selectedRoleId", selectedRoleId);
        if (permissions    != null) c.put("permissions",    permissions);
        return build(c, username, accessTokenExpiryMs);
    }

    */
/** Generic — for backward compat and special cases *//*

    public String generateTokenWithClaims(Map<String, Object> claims, long expiryMillis) {
        String subject = Optional.ofNullable(claims.get("username"))
                .map(Object::toString)
                .orElse(Optional.ofNullable(claims.get("sub")).map(Object::toString).orElse("unknown"));
        return build(claims, subject, expiryMillis);
    }

    */
/** Legacy single-role token — kept for refresh-token endpoint *//*

    public String generateToken(Long userId, String username, String roleName,
                                String clientCode, Integer selectedRoleId) {
        Map<String, Object> c = new HashMap<>();
        c.put("userId",       userId);
        c.put("username",     username);
        c.put("roles",        roleName);
        c.put("client_code",  clientCode);
        c.put("clientCode",   clientCode);
        if (selectedRoleId != null) c.put("selectedRoleId", selectedRoleId);
        return build(c, username, accessTokenExpiryMs);
    }

   */
/* public String generateClientToken(String clientId, String clientName, String scope, long expirationMs) {
        Date now = new Date();
        Date expiry = new Date(now.getTime() + expirationMs);
        return Jwts.builder()
                .setSubject(clientId)              // sub claim
                .claim("client_name", clientName)
                .claim("scope", scope)            // e.g., "data:read,data:write"
                .claim("grant_type", "client_credentials")
                .setIssuedAt(now)
                .setExpiration(expiry)
                .setIssuer("https://www.tamsen.in")
                .setAudience("tamsen-api")
                .signWith(secretKey, SignatureAlgorithm.HS256)
                .compact();
    }*//*



    */
/** Refresh token — 7-day expiry *//*

    public String generateRefreshToken(Long userId, String subject) {
        Map<String, Object> c = new HashMap<>();
        c.put("userId",    userId);
        c.put("tokenType", "refresh");
        return build(c, subject, 7L * 24 * 60 * 60 * 1000);
    }

    private String build(Map<String, Object> claims, String subject, long expiryMs) {
        Date now    = new Date();
        Date expiry = new Date(now.getTime() + expiryMs);
        return Jwts.builder()
                .setClaims(claims)
                .setSubject(subject)
                .setIssuedAt(now)
                .setExpiration(expiry)
                .signWith(secretKey, SignatureAlgorithm.HS256)
                .compact();
    }

    // ── Token parsing ─────────────────────────────────────────────────

    public Claims getClaims(String token) {
        return Jwts.parserBuilder()
                .setSigningKey(secretKey)
                .setAllowedClockSkewSeconds(60)
                .build()
                .parseClaimsJws(token)
                .getBody();
    }

    public boolean validateToken(String token) {
        try { getClaims(token); return true; }
        catch (JwtException | IllegalArgumentException e) { return false; }
    }

    public String getUserType(String token) {
        Object v = getClaims(token).get("userType");
        return v == null ? "USER" : v.toString();
    }

    public boolean isMasterAdmin(String token) {
        Object v = getClaims(token).get("isMasterAdmin");
        return Boolean.parseBoolean(String.valueOf(v));
    }

    public boolean isSuperAdmin(String token) {
        Object v = getClaims(token).get("isSuperAdmin");
        return Boolean.parseBoolean(String.valueOf(v));
    }

    public Long getUserId(String token) {
        Object raw = getClaims(token).get("userId");
        if (raw == null) return null;
        if (raw instanceof Number) return ((Number) raw).longValue();
        try { return Long.valueOf(String.valueOf(raw)); } catch (Exception e) { return null; }
    }

    public Long getTenantIdFromToken(String token) {
        Object tid = getClaims(token).get("tenantId");
        return tid != null ? ((Number) tid).longValue() : null;
    }

    public String getClientCode(String token) {
        Claims c = getClaims(token);
        Object v = c.get("clientCode");
        if (v == null) v = c.get("client_code");
        return v == null ? null : String.valueOf(v);
    }

    public String getRoles(String token) {
        Object raw = getClaims(token).get("roles");
        if (raw == null) return null;
        if (raw instanceof String) return (String) raw;
        if (raw instanceof Collection)
            return ((Collection<?>) raw).stream().map(Object::toString).collect(Collectors.joining(","));
        return raw.toString();
    }

    public Integer getSelectedRoleIdFromToken(String token) {
        Object raw = getClaims(token).get("selectedRoleId");
        if (raw == null) return null;
        if (raw instanceof Number) return ((Number) raw).intValue();
        try { return Integer.valueOf(String.valueOf(raw)); } catch (Exception e) { return null; }
    }

    public String getSubject(String token)    { return getClaims(token).getSubject(); }
    public Date getExpiration(String token)   { return getClaims(token).getExpiration(); }
    public long getAccessTokenExpiryMillis()  { return accessTokenExpiryMs; }
*/
/*
    public SecretKey getSecretKey() {
        return secretKey;
    }*//*



    public SecretKey getSecretKey() {
        return secretKey;
    }

    public String getClientName(String token) { return getClaims(token).get("client_name", String.class); }
    public String getScope(String token)      { return getClaims(token).get("scope", String.class); }

    public String getClaim(String token, String key) {
        Object v = getClaims(token).get(key);
        return v == null ? null : String.valueOf(v);
    }

    public Map<String, Object> parseClaimsAsMap(String token) {
        Claims c = getClaims(token);
        Map<String, Object> map = new HashMap<>(c);
        map.putIfAbsent("sub", c.getSubject());
        return map;
    }
}

*/









































//=================================

   /* // add the client code for param
    public String generateToken(Long userId, String username, String roles, String clientcode) {

        Date now = new Date();
        Date expiry = new Date(now.getTime() + expiration);
       // return Jwts.builder()
        JwtBuilder b = Jwts.builder()
                .setSubject(username)
                .claim("userId", userId)
                .claim("roles", roleName)
                .claim("client_code", clientcode)   // add the claims for client code

               // .setIssuedAt(new Date())
                .setIssuedAt(now)
                .setExpiration(expiry)
                .signWith(secretKey, SignatureAlgorithm.HS256);
        if (selectedRoleId != null) b.claim("selectedRoleId", selectedRoleId);
             return b.compact();
    }*/

