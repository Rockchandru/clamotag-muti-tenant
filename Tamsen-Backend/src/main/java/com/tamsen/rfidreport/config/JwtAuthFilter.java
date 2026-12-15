// ================================================================
// FILE: config/JwtAuthFilter.java  — FINAL
// ================================================================

package com.tamsen.rfidreport.config;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.MalformedJwtException;
import io.jsonwebtoken.security.SignatureException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.*;
import java.util.stream.Collectors;

/**
 * JwtAuthFilter — FINAL complete version.
 *
 * Fixes applied:
 *  FIX #1 + #2 — branchId extracted from token, set in TenantContext and request attribute
 *  FIX #1      — isBranchManager flag set in TenantContext for BRANCH_MANAGER userType
 */
@Slf4j
@Component
public class JwtAuthFilter extends OncePerRequestFilter {

    private final JwtUtil jwtUtil;
    private final TenantScopeResolver tenantScopeResolver;

    public JwtAuthFilter(JwtUtil jwtUtil, TenantScopeResolver tenantScopeResolver) {
        this.jwtUtil = jwtUtil;
        this.tenantScopeResolver = tenantScopeResolver;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req,
                                    HttpServletResponse res,
                                    FilterChain chain)
            throws ServletException, IOException {

        String header = req.getHeader("Authorization");
        if (header == null || !header.startsWith("Bearer ")) {
            chain.doFilter(req, res);
            return;
        }

        String token = header.substring(7);
        try {
            Claims claims          = jwtUtil.getClaims(token);
            // The external client-credentials token has no web user or tenant claims.
            // Authenticate it only for the legacy RFID integration endpoint, before
            // the internal application's tenant/RBAC resolution is attempted.
            if (HttpMethod.GET.matches(req.getMethod())
                    && "/api/rfid-records".equals(req.getServletPath())
                    && "client_credentials".equals(claims.get("grant_type"))) {
                if (!"https://www.tamsen.in".equals(claims.getIssuer())
                        || !"tamsen-api".equals(claims.getAudience())
                        || claims.getSubject() == null || claims.getSubject().isBlank()
                        || claims.get("client_name") == null
                        || claims.get("scope") == null) {
                    sendError(res, HttpStatus.UNAUTHORIZED, "Invalid client token.");
                    return;
                }
                String clientName = claims.get("client_name", String.class);
                String scope = claims.get("scope", String.class);
                List<SimpleGrantedAuthority> authorities = Arrays.stream(scope.split(","))
                        .map(s -> new SimpleGrantedAuthority("ROLE_API_" + s.toUpperCase()))
                        .toList();
                UsernamePasswordAuthenticationToken authentication =
                        new UsernamePasswordAuthenticationToken(clientName, null, authorities);
                Map<String, Object> details = new HashMap<>();
                details.put("scope", scope);
                details.put("claims", claims);
                authentication.setDetails(details);
                SecurityContextHolder.getContext().setAuthentication(authentication);
                chain.doFilter(req, res);
                return;
            }
            String userType        = Optional.ofNullable(claims.get("userType"))
                    .map(Object::toString).orElse("USER");
            Long   companyIdFromToken = jwtUtil.getCompanyIdFromToken(token);
            TenantContext.setPermissions(extractPermissions(claims)); // RBAC-008
            String companyCode        = jwtUtil.getCompanyCodeFromToken(token);
            Long   branchIdFromToken  = jwtUtil.getBranchIdFromToken(token);  // FIX #2

            // ── Populate TenantContext ────────────────────────────────
            String jwtClientCode = jwtUtil.getClientCode(token);
            TenantScope tenantScope = tenantScopeResolver.resolve(
                    userType,
                    jwtClientCode,
                    jwtUtil.getTenantIdFromToken(token),
                    req.getHeader(TenantScopeResolver.SELECTED_CLIENT_HEADER));
            String effectiveClientCode = tenantScope.clientCode();
            TenantContext.setTenantScope(tenantScope);

            if (!"MASTERADMIN".equals(userType)) {
                assertNoClientOverride(req.getParameter("clientCode"), effectiveClientCode);
                assertNoClientOverride(req.getParameter("client_code"), effectiveClientCode);
            }

            switch (userType) {
                case "MASTERADMIN" -> {
                    TenantContext.setMasterAdmin(true);
                    TenantContext.setTenantSuperAdmin(false);
                    TenantContext.setCompanyAdmin(false);
                    TenantContext.setBranchManager(false);
                    TenantContext.setUserType("MASTERADMIN");
                    TenantContext.setClientCode(effectiveClientCode);
                    TenantContext.setTenantId(tenantScope.tenantId());
                    TenantContext.setUserId(jwtUtil.getUserId(token));
                }
                case "SUPERADMIN" -> {
                    TenantContext.setTenantId(jwtUtil.getTenantIdFromToken(token));
                    TenantContext.setTenantSuperAdmin(true);
                    TenantContext.setMasterAdmin(false);
                    TenantContext.setCompanyAdmin(false);
                    TenantContext.setBranchManager(false);
                    TenantContext.setUserType("SUPERADMIN");
                    TenantContext.setClientCode(effectiveClientCode);
                    TenantContext.setUserId(jwtUtil.getUserId(token));
                }
                case "COMPANY_ADMIN" -> {
                    TenantContext.setTenantId(jwtUtil.getTenantIdFromToken(token));
                    TenantContext.setCompanyId(companyIdFromToken);
                    TenantContext.setMasterAdmin(false);
                    TenantContext.setTenantSuperAdmin(false);
                    TenantContext.setCompanyAdmin(true);
                    TenantContext.setBranchManager(false);
                    TenantContext.setUserType("COMPANY_ADMIN");
                    TenantContext.setClientCode(effectiveClientCode);
                    TenantContext.setUserId(jwtUtil.getUserId(token));
                }
                case "BRANCH_MANAGER" -> {
                    // FIX #1: full branch-level context
                    TenantContext.setTenantId(jwtUtil.getTenantIdFromToken(token));
                    TenantContext.setCompanyId(companyIdFromToken);
                    TenantContext.setBranchId(branchIdFromToken);              // FIX #2
                    TenantContext.setMasterAdmin(false);
                    TenantContext.setTenantSuperAdmin(false);
                    TenantContext.setCompanyAdmin(false);
                    TenantContext.setBranchManager(true);                      // FIX #1
                    TenantContext.setUserType("BRANCH_MANAGER");
                    TenantContext.setClientCode(effectiveClientCode);
                    TenantContext.setUserId(jwtUtil.getUserId(token));
                }
                default -> { // USER, STAFF, NURSE
                    TenantContext.setTenantId(jwtUtil.getTenantIdFromToken(token));
                    TenantContext.setCompanyId(companyIdFromToken);
                    TenantContext.setBranchId(branchIdFromToken);              // FIX #2
                    TenantContext.setMasterAdmin(false);
                    TenantContext.setTenantSuperAdmin(false);
                    TenantContext.setCompanyAdmin(false);
                    TenantContext.setBranchManager(false);
                    TenantContext.setUserType(userType);
                    TenantContext.setClientCode(effectiveClientCode);
                    TenantContext.setUserId(jwtUtil.getUserId(token));
                }
            }

            // ── SECURITY: validate MASTER clientCode is only used by MASTERADMIN ──
            String jwtCC = jwtClientCode;
            if ("MASTER".equals(jwtCC) && !"MASTERADMIN".equals(userType)) {
                res.setStatus(HttpServletResponse.SC_FORBIDDEN);
                res.setContentType("application/json");
                res.getWriter().write("{\"success\":false,\"message\":\"Forbidden: MASTER client code requires MASTERADMIN privileges\"}");
                return;
            }

            // Also validate X-Client-Code header: non-MASTERADMIN cannot override to MASTER
            String headerCC = req.getHeader("X-Client-Code");
            if ("MASTER".equals(headerCC) && !"MASTERADMIN".equals(userType)) {
                res.setStatus(HttpServletResponse.SC_FORBIDDEN);
                res.setContentType("application/json");
                res.getWriter().write("{\"success\":false,\"message\":\"Forbidden: MASTER client code requires MASTERADMIN privileges\"}");
                return;
            }

            // ── Request attributes ────────────────────────────────────
            req.setAttribute("userType",      userType);
            req.setAttribute(TenantScopeResolver.CLIENT_ATTRIBUTE,
                    effectiveClientCode == null ? "" : effectiveClientCode);
            req.setAttribute(TenantScopeResolver.SCOPE_ATTRIBUTE, tenantScope);
            req.setAttribute("isSuperAdmin",  "SUPERADMIN".equals(userType) || "MASTERADMIN".equals(userType));
            req.setAttribute("isMasterAdmin", "MASTERADMIN".equals(userType));

            Long tenantIdFromToken = jwtUtil.getTenantIdFromToken(token);
            if (tenantIdFromToken  != null) req.setAttribute("tenantId",  tenantIdFromToken);
            if (companyIdFromToken != null) req.setAttribute("companyId", companyIdFromToken);
            if (branchIdFromToken  != null) req.setAttribute("branchId",  branchIdFromToken);  // FIX #2
            if (companyCode        != null) req.setAttribute("companyCode", companyCode);

            Integer sel = jwtUtil.getSelectedRoleIdFromToken(token);
            if (sel != null) req.setAttribute("selectedRoleId", sel);

            // ── Spring Security auth ──────────────────────────────────
            if (SecurityContextHolder.getContext().getAuthentication() == null) {
                List<SimpleGrantedAuthority> authorities = buildAuthorities(userType, claims);
                Long principal = jwtUtil.getUserId(token);

                UsernamePasswordAuthenticationToken auth =
                        new UsernamePasswordAuthenticationToken(principal, null, authorities);

                Map<String, Object> details = new HashMap<>();
                details.put("userType",      userType);
                details.put("clientCode",    effectiveClientCode == null ? "" : effectiveClientCode);
                details.put("isSuperAdmin",  TenantContext.isTenantSuperAdmin());
                details.put("isMasterAdmin", TenantContext.isMasterAdmin());
                details.put("claims",        new HashMap<>(claims));
                if (tenantIdFromToken  != null) details.put("tenantId",  tenantIdFromToken);
                if (companyIdFromToken != null) details.put("companyId", companyIdFromToken);
                if (branchIdFromToken  != null) details.put("branchId",  branchIdFromToken);
                auth.setDetails(details);

                SecurityContextHolder.getContext().setAuthentication(auth);
                log.debug("Auth: userType={} userId={} tenantId={} companyId={} branchId={}",
                        userType, principal, tenantIdFromToken, companyIdFromToken, branchIdFromToken);
            }

            chain.doFilter(req, res);

        } catch (SecurityException e) {
            SecurityContextHolder.clearContext();
            sendError(res, HttpStatus.FORBIDDEN, e.getMessage());
        } catch (IllegalArgumentException e) {
            SecurityContextHolder.clearContext();
            sendError(res, HttpStatus.BAD_REQUEST, e.getMessage());
        } catch (ExpiredJwtException e) {
            SecurityContextHolder.clearContext();
            sendError(res, HttpStatus.UNAUTHORIZED, "Token expired. Please log in again.");
        } catch (SignatureException e) {
            SecurityContextHolder.clearContext();
            sendError(res, HttpStatus.UNAUTHORIZED, "Invalid token signature.");
        } catch (MalformedJwtException e) {
            SecurityContextHolder.clearContext();
            sendError(res, HttpStatus.UNAUTHORIZED, "Malformed token.");
        } catch (Exception e) {
            SecurityContextHolder.clearContext();
            log.error("JWT filter error: {}", e.getMessage());
            sendError(res, HttpStatus.UNAUTHORIZED, "Invalid token.");
        } finally {
            TenantContext.clear(); // CRITICAL — always clean up thread-local
        }
    }

    private void assertNoClientOverride(String requestedClientCode, String authenticatedClientCode) {
        if (requestedClientCode != null && !requestedClientCode.isBlank()
                && !requestedClientCode.trim().equalsIgnoreCase(authenticatedClientCode)) {
            throw new SecurityException("Cross-tenant clientCode override is forbidden");
        }
    }

    private List<SimpleGrantedAuthority> buildAuthorities(String userType, Claims claims) {
        List<SimpleGrantedAuthority> list = new ArrayList<>();
        switch (userType) {
            case "MASTERADMIN" -> {
                list.add(new SimpleGrantedAuthority("ROLE_MASTERADMIN"));
                list.add(new SimpleGrantedAuthority("ROLE_SUPER_ADMIN"));
            }
            case "SUPERADMIN" -> {
                list.add(new SimpleGrantedAuthority("ROLE_SUPERADMIN"));
                list.add(new SimpleGrantedAuthority("ROLE_SUPER_ADMIN"));
            }
            case "COMPANY_ADMIN" -> list.add(new SimpleGrantedAuthority("ROLE_COMPANY_ADMIN"));
            case "BRANCH_MANAGER" -> list.add(new SimpleGrantedAuthority("ROLE_BRANCH_MANAGER"));
            default -> {
                List<String> names = extractRoleNames(claims.get("roles"));
                names.forEach(r -> list.add(new SimpleGrantedAuthority("ROLE_" + r.toUpperCase())));
                if (list.isEmpty()) list.add(new SimpleGrantedAuthority("ROLE_USER"));
            }
        }
        return list;
    }

    /** RBAC-008: pull the granular permission names from the JWT "permissions" claim. */
    private Set<String> extractPermissions(Claims claims) {
        Set<String> out = new HashSet<>();
        Object raw = claims.get("permissions");
        if (raw == null) return out;
        if (raw instanceof String s) {
            Arrays.stream(s.split(",")).map(String::trim).filter(x -> !x.isEmpty()).forEach(out::add);
        } else if (raw instanceof Collection<?> c) {
            for (Object o : c) {
                if (o instanceof String s) out.add(s);
                else if (o != null) out.add(o.toString());
            }
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private List<String> extractRoleNames(Object raw) {
        List<String> out = new ArrayList<>();
        if (raw == null) return out;
        if (raw instanceof String s) {
            Arrays.stream(s.split(",")).map(String::trim).filter(r -> !r.isEmpty()).forEach(out::add);
        } else if (raw instanceof List<?> list) {
            for (Object o : list) {
                if (o instanceof String s) out.add(s);
                else if (o instanceof Map<?,?> m) {
                    Object rn = m.get("roleName");
                    if (rn != null) out.add(rn.toString());
                }
            }
        }
        return out;
    }

    private void sendError(HttpServletResponse res, HttpStatus status, String msg) throws IOException {
        res.setStatus(status.value());
        res.setContentType(MediaType.APPLICATION_JSON_VALUE);
        res.getWriter().write(String.format(
                "{\"status\":%d,\"errorCode\":\"AUTH-%d\",\"message\":\"%s\"}",
                status.value(), status.value(), msg.replace("\"", "\\\"")));
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest req) {
        String p = req.getServletPath();
        return p.equals("/api/auth/login")
                || p.equals("/api/auth/generateToken")
                || p.equals("/api/auth/clients")
                || p.equals("/api/auth/refresh-token")
                || p.startsWith("/public/")
                || p.startsWith("/static/");
    }
}






















/*   // recent update code
package com.tamsen.rfidreport.config;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.MalformedJwtException;
import io.jsonwebtoken.security.SignatureException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Component
public class JwtAuthFilter extends OncePerRequestFilter {

    private final JwtUtil jwtUtil;

    public JwtAuthFilter(JwtUtil jwtUtil) { this.jwtUtil = jwtUtil; }

    @Override
    protected void doFilterInternal(HttpServletRequest req,
                                    HttpServletResponse res,
                                    FilterChain chain)
            throws ServletException, IOException {

        String header = req.getHeader("Authorization");
        if (header == null || !header.startsWith("Bearer ")) {
            chain.doFilter(req, res);
            return;
        }

        String token = header.substring(7);
        try {
            Claims claims   = jwtUtil.getClaims(token);
            String userType = Optional.ofNullable(claims.get("userType"))
                    .map(Object::toString).orElse("USER");

            // ── Populate TenantContext ────────────────────────────────
            switch (userType) {
                case "MASTERADMIN" -> {
                    TenantContext.setMasterAdmin(true);
                    TenantContext.setTenantSuperAdmin(false);
                    TenantContext.setUserType("MASTERADMIN");
                    TenantContext.setUserId(jwtUtil.getUserId(token));
                }
                case "SUPERADMIN" -> {
                    TenantContext.setTenantId(jwtUtil.getTenantIdFromToken(token));
                    TenantContext.setTenantSuperAdmin(true);
                    TenantContext.setMasterAdmin(false);
                    TenantContext.setUserType("SUPERADMIN");
                    TenantContext.setClientCode(jwtUtil.getClientCode(token));
                    TenantContext.setUserId(jwtUtil.getUserId(token));
                }
                default -> { // USER
                    TenantContext.setTenantId(jwtUtil.getTenantIdFromToken(token));
                    TenantContext.setMasterAdmin(false);
                    TenantContext.setTenantSuperAdmin(false);
                    TenantContext.setUserType("USER");
                    TenantContext.setClientCode(jwtUtil.getClientCode(token));
                    TenantContext.setUserId(jwtUtil.getUserId(token));
                }
            }

            // ── Request attributes (used by controllers) ──────────────
            req.setAttribute("userType",      userType);
            req.setAttribute("clientCode",    jwtUtil.getClientCode(token));
            req.setAttribute("isSuperAdmin",  "SUPERADMIN".equals(userType) || "MASTERADMIN".equals(userType));
            req.setAttribute("isMasterAdmin", "MASTERADMIN".equals(userType));
            Long tenantIdFromToken = jwtUtil.getTenantIdFromToken(token);
            if (tenantIdFromToken != null) req.setAttribute("tenantId", tenantIdFromToken);
            Integer sel = jwtUtil.getSelectedRoleIdFromToken(token);
            if (sel != null) req.setAttribute("selectedRoleId", sel);

            // ── Build Spring Security auth ────────────────────────────
            if (SecurityContextHolder.getContext().getAuthentication() == null) {
                List<SimpleGrantedAuthority> authorities = buildAuthorities(userType, claims);
                Object principal = jwtUtil.getUserId(token);

                UsernamePasswordAuthenticationToken auth =
                        new UsernamePasswordAuthenticationToken(principal, null, authorities);

                Map<String, Object> details = new HashMap<>();
                details.put("userType",      userType);
                details.put("clientCode",    jwtUtil.getClientCode(token));
                details.put("isSuperAdmin",  TenantContext.isTenantSuperAdmin());
                details.put("isMasterAdmin", TenantContext.isMasterAdmin());
                details.put("claims",        new HashMap<>(claims));
                if (tenantIdFromToken != null) details.put("tenantId", tenantIdFromToken);
                auth.setDetails(details);

                SecurityContextHolder.getContext().setAuthentication(auth);
                log.debug("Auth: userType={} userId={} tenantId={}", userType, principal, tenantIdFromToken);
            }

            chain.doFilter(req, res);

        } catch (ExpiredJwtException e) {
            SecurityContextHolder.clearContext();
            sendError(res, HttpStatus.UNAUTHORIZED, "Token Expired");
        } catch (SignatureException e) {
            SecurityContextHolder.clearContext();
            sendError(res, HttpStatus.UNAUTHORIZED, "Invalid Token Signature");
        } catch (MalformedJwtException e) {
            SecurityContextHolder.clearContext();
            sendError(res, HttpStatus.UNAUTHORIZED, "Malformed Token");
        } catch (Exception e) {
            SecurityContextHolder.clearContext();
            log.error("JWT error: {}", e.getMessage());
            sendError(res, HttpStatus.UNAUTHORIZED, "Invalid Token");
        } finally {
            TenantContext.clear(); // CRITICAL — always clean up
        }
    }

    private List<SimpleGrantedAuthority> buildAuthorities(String userType, Claims claims) {
        List<SimpleGrantedAuthority> list = new ArrayList<>();
        switch (userType) {
            case "MASTERADMIN" -> {
                list.add(new SimpleGrantedAuthority("ROLE_MASTERADMIN"));
                list.add(new SimpleGrantedAuthority("ROLE_SUPER_ADMIN")); // backward compat
            }
            case "SUPERADMIN" -> {
                list.add(new SimpleGrantedAuthority("ROLE_SUPERADMIN"));
                list.add(new SimpleGrantedAuthority("ROLE_SUPER_ADMIN")); // backward compat
            }
            default -> {
                List<String> names = extractRoleNames(claims.get("roles"));
                names.forEach(r -> list.add(new SimpleGrantedAuthority("ROLE_" + r.toUpperCase())));
                if (list.isEmpty()) list.add(new SimpleGrantedAuthority("ROLE_USER"));
            }
        }
        return list;
    }

    @SuppressWarnings("unchecked")
    private List<String> extractRoleNames(Object raw) {
        List<String> out = new ArrayList<>();
        if (raw == null) return out;
        if (raw instanceof String s) {
            Arrays.stream(s.split(",")).map(String::trim).filter(r -> !r.isEmpty()).forEach(out::add);
        } else if (raw instanceof List<?> list) {
            for (Object o : list) {
                if (o instanceof String s) out.add(s);
                else if (o instanceof Map<?,?> m) {
                    Object rn = m.get("roleName"); if (rn != null) out.add(rn.toString());
                }
            }
        }
        return out;
    }

    private void sendError(HttpServletResponse res, HttpStatus status, String msg) throws IOException {
        res.setStatus(status.value());
        res.setContentType(MediaType.APPLICATION_JSON_VALUE);
        res.getWriter().write(String.format("{\"status\":%d,\"error\":\"%s\"}",
                status.value(), msg.replace("\"", "\\\"")));
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest req) {
        String p = req.getServletPath();
        return p.equals("/api/auth/login")
                || p.equals("/api/auth/generateToken")
                || p.equals("/api/auth/clients")
                || p.equals("/api/auth/refresh-token")
                || p.startsWith("/public/")
                || p.startsWith("/static/");
    }
}
*/







































// below here the rolebased implementation before code backup



/*
package com.tamsen.rfidreport.config;

import com.tamsen.rfidreport.exception.CustomMessageException;
import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Component
public class JwtAuthFilter extends OncePerRequestFilter {

    private final JwtUtil jwtUtil;

    public JwtAuthFilter(JwtUtil jwtUtil) {
        this.jwtUtil = jwtUtil;
    }

    @Override
//    protected void doFilterInternal(HttpServletRequest request,
//                                    HttpServletResponse response,
//                                    FilterChain filterChain)
//            throws ServletException, IOException {
//
//        String authHeader = request.getHeader("Authorization");
//        String token = null;
//
//
//        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
//            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
//            response.getWriter().write("Missing Authorization token");
//            return;
//        }
//
//        token = authHeader.substring(7);
//
//        try {
//            if (!jwtUtil.validateToken(token)) {
//                throw new InsufficientAuthenticationException("JWT token expired or invalid");
//            }
//            if (SecurityContextHolder.getContext().getAuthentication() == null) {
//
//                Long userId = jwtUtil.getUserId(token);
//                String roles = jwtUtil.getRoles(token);
//
//                String clientCode = jwtUtil.getClientCode(token);              // clientcode based login report
//
//
//                UsernamePasswordAuthenticationToken auth =
//                        new UsernamePasswordAuthenticationToken(
//                                userId,
//                                null,
//                                List.of(new SimpleGrantedAuthority("ROLE_" + roles))
//                        );
//
//                auth.setDetails(clientCode);
//                SecurityContextHolder.getContext().setAuthentication(auth);
//                System.out.println("Calling path: " + request.getServletPath());
//
//            }
//        } catch (Exception ex) {
//
//            SecurityContextHolder.clearContext();
//            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
//            response.getWriter().write("Invalid token");
//            return;
//        }
//        filterChain.doFilter(request, response);
//    }

    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain)
            throws ServletException, IOException {

        String authHeader = request.getHeader("Authorization");

        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            //response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            //response.getWriter().write("Missing Authorization token");
             filterChain.doFilter(request, response);

            return;
        }

        String token = authHeader.substring(7);

        try {
            if (!jwtUtil.validateToken(token)) {
                throw new CustomMessageException(HttpStatus.UNAUTHORIZED, "EXP-404", "Token Expired or Malfunctioned Token");
            }

            if (SecurityContextHolder.getContext().getAuthentication() == null) {
                Claims claims = jwtUtil.getClaims(token);
                log.debug("JWT claims: {}", claims);


               // Map<String, Object> claims = jwtUtil.getClaims(token);
               // log.info("Claims {}",claims);
                // Internal user token
                if (claims.containsKey("roles")) {
                    Long userId = jwtUtil.getUserId(token);
                   // String roles = jwtUtil.getRoles(token);
                    String rolesClaim = jwtUtil.getRoles(token);

                    String clientCode = jwtUtil.getClientCode(token);
                    Integer selectedRoleId = jwtUtil.getSelectedRoleIdFromToken(token);

                    if (rolesClaim == null || rolesClaim.isBlank()) {
                        throw new InsufficientAuthenticationException("Missing roles claim");
                    }


                    */
/*
                    List<SimpleGrantedAuthority> authorities = Arrays.stream(roles.split(","))
                            .map(r -> new SimpleGrantedAuthority("ROLE_" + r.trim()))
                            .toList();*//*


                    List<SimpleGrantedAuthority> authorities = Arrays.stream(rolesClaim.split(","))
                            .map(String::trim)
                            .filter(s -> !s.isEmpty())
                            .map(r -> new SimpleGrantedAuthority("ROLE_" + r.toUpperCase()))
                            .collect(Collectors.toList());

                    UsernamePasswordAuthenticationToken auth =
                            new UsernamePasswordAuthenticationToken(userId, null, authorities);
                    auth.setDetails(clientCode);

                    Map<String, Object> details = new HashMap<>();
                    details.put("clientCode", clientCode);
                    details.put("selectedRoleId", selectedRoleId);
                    details.put("claims", claims);
                    auth.setDetails(details);

                    SecurityContextHolder.getContext().setAuthentication(auth);
                    log.debug("Authenticated userId={} roles={}", userId, rolesClaim);
                }
                // Third-party client token
                else if (claims.containsKey("scope") || claims.containsKey("grant_type")) {
                    String clientName = jwtUtil.getClientName(token);
                    String scope = jwtUtil.getScope(token);
                    log.info("Comes third party");
                    // Optional: validate issuer & audience
                    String iss = (String) claims.get("iss");
                    String aud = (String) claims.get("aud");

                    if (iss != null && aud != null) {
                        if (!"https://www.tamsen.in".equals(iss) || !"tamsen-api".equals(aud)) {
                            throw new InsufficientAuthenticationException("Invalid token issuer/audience");
                        }
                    }


                    //List<SimpleGrantedAuthority> authorities = Arrays.stream(scope.split(","))
                    List<SimpleGrantedAuthority> authorities = Arrays.stream(Optional.ofNullable(scope).orElse("")
                                    .split(","))
                            .map(s -> new SimpleGrantedAuthority("ROLE_API_" + s.toUpperCase()))
                            .collect(Collectors.toList());

                    log.info("{}",authorities);
                    UsernamePasswordAuthenticationToken auth =
                            new UsernamePasswordAuthenticationToken(clientName, null, authorities);

                    Map<String, Object> details = new HashMap<>();
                    details.put("scope", scope);
                    details.put("claims", claims);
                    auth.setDetails(details);


                    SecurityContextHolder.getContext().setAuthentication(auth);
                    log.debug("Authenticated clientName={} scope={}", clientName, scope);
                }
               */
/* else {
                    throw new InsufficientAuthenticationException("Unknown token type");
                }*//*

            }

            filterChain.doFilter(request, response);

        } catch (InsufficientAuthenticationException iae) {
            SecurityContextHolder.clearContext();
            sendError(response, HttpStatus.UNAUTHORIZED, iae.getMessage());

        } catch (Exception ex) {
            SecurityContextHolder.clearContext();
            log.error("JWT processing error", ex);

            sendError(response, HttpStatus.UNAUTHORIZED, "Invalid token");

            //response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            //response.getWriter().write("Invalid token");
            //return;
        }

       // filterChain.doFilter(request, response);
    }

    private void sendError(HttpServletResponse response, HttpStatus status, String message) throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        String body = String.format("{\"status\":%d,\"error\":\"%s\"}", status.value(), escapeJson(message));
        response.getWriter().write(body);
    }

    private boolean isValidApiKey(String apiKey) {
        return apiKey.equalsIgnoreCase("1001");
    }

    private String escapeJson(String s) {
        if (s == null) return "";
        return s.replace("\"", "\\\"");
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getServletPath();
        //return path.startsWith("/api/auth/");
        return path.startsWith("/api/auth/") || path.startsWith("/public/") || path.startsWith("/static/");

    }


}

*/
