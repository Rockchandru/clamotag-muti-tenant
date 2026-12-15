package com.tamsen.rfidreport.controller;

import com.tamsen.rfidreport.config.JwtUtil;
import com.tamsen.rfidreport.config.TenantContext;
import com.tamsen.rfidreport.config.TenantScope;
import com.tamsen.rfidreport.dto.PagedResponse;
import com.tamsen.rfidreport.dto.StaffPerformanceDTO;
import com.tamsen.rfidreport.service.PerformanceService;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;

import java.time.LocalDate;
import java.util.Collections;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * PHASE-1 SCOPE SAFETY — performance controller boundary.
 *
 * MASTERADMIN with no selected client (GLOBAL scope) must be short-circuited
 * into an empty paginated 200 BEFORE the service is ever called, so the
 * unscoped raw Main query is never scheduled.
 */
@ExtendWith(MockitoExtension.class)
class PerformanceControllerScopeTest {

    @Mock private PerformanceService performanceService;
    @Mock private JwtUtil jwtUtil;
    @InjectMocks private PerformanceController controller;

    @Mock private Authentication authentication;
    @Mock private HttpServletRequest request;

    private final LocalDate from = LocalDate.of(2026, 5, 1);
    private final LocalDate to   = LocalDate.of(2026, 5, 30);

    @AfterEach
    void clearContext() {
        TenantContext.clear();
    }

    // CASE A: MASTERADMIN, no selected client (null/blank) → empty 200, no service call
    @Test
    void masterGlobalScopeTopReturnsEmptyPageAndSkipsService() {
        TenantContext.setMasterAdmin(true);
        TenantContext.setTenantScope(TenantScope.global());
        when(authentication.getDetails()).thenReturn(Map.of("clientCode", ""));
        when(request.getAttribute("clientCode")).thenReturn("");

        ResponseEntity<?> r = controller.getTopPerformingStaff(
                authentication, request, from, to, null, null, 1, 10);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        PagedResponse<?> body = (PagedResponse<?>) r.getBody();
        assertNotNull(body);
        assertEquals(0, body.getTotalRecords());
        assertTrue(body.getData().isEmpty());
        verify(performanceService, never()).getTopPerformingStaff(any(), any(), any(), any(), anyInt(), anyInt());
    }

    // CASE A on LOW endpoint
    @Test
    void masterGlobalScopeLowReturnsEmptyPageAndSkipsService() {
        TenantContext.setMasterAdmin(true);
        TenantContext.setTenantScope(TenantScope.global());
        when(authentication.getDetails()).thenReturn(java.util.Collections.singletonMap("clientCode", null));
        when(request.getAttribute("clientCode")).thenReturn("");

        ResponseEntity<?> r = controller.getLowPerformingStaff(
                authentication, request, from, to, null, null, 1, 10);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        PagedResponse<?> body = (PagedResponse<?>) r.getBody();
        assertNotNull(body);
        assertEquals(0, body.getTotalRecords());
        verify(performanceService, never()).getLowPerformingStaff(any(), any(), any(), any(), anyInt(), anyInt());
    }

    // CASE A on COMPLIANCE endpoint
    @Test
    void masterGlobalScopeComplianceReturnsEmptyPageAndSkipsService() {
        TenantContext.setMasterAdmin(true);
        TenantContext.setTenantScope(TenantScope.global());
        when(authentication.getDetails()).thenReturn(Map.of("client_code", ""));
        when(request.getAttribute("clientCode")).thenReturn("");

        ResponseEntity<?> r = controller.getRoleCompliance(
                authentication, request, from, to, null, null, 1, 10);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        PagedResponse<?> body = (PagedResponse<?>) r.getBody();
        assertNotNull(body);
        assertEquals(0, body.getTotalRecords());
        verify(performanceService, never()).getRoleCompliance(any(), any(), any(), any(), anyInt(), anyInt());
    }

    // CASE C: MASTERADMIN with a valid selected client → scoped service call
    @Test
    void masterWithSelectedClientCallsServiceScoped() {
        TenantContext.setMasterAdmin(true);
        TenantContext.setTenantScope(TenantScope.client("1001", 1L));
        when(authentication.getDetails()).thenReturn(Map.of("clientCode", "1001"));
        when(request.getAttribute("clientCode")).thenReturn("1001");

        PagedResponse<StaffPerformanceDTO> expected = new PagedResponse<>(
                "2026-05-01", "2026-05-30", "ALL", 1, 10, 0L,
                new PagedResponse.OverallSummary(), Collections.emptyList());
        when(performanceService.getTopPerformingStaff(from, to, null, "1001", 1, 10))
                .thenReturn(expected);

        ResponseEntity<?> r = controller.getTopPerformingStaff(
                authentication, request, from, to, null, null, 1, 10);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        verify(performanceService).getTopPerformingStaff(from, to, null, "1001", 1, 10);
    }

    // Non-master with no resolvable client → existing 401 contract preserved
    @Test
    void nonMasterWithoutClientStill401() {
        TenantContext.setTenantScope(TenantScope.client("1001", 1L));
        when(authentication.getDetails()).thenReturn(Map.of("clientCode", ""));
        when(request.getAttribute("clientCode")).thenReturn("");

        ResponseEntity<?> r = controller.getRoleCompliance(
                authentication, request, from, to, null, null, 1, 10);

        assertEquals(HttpStatus.UNAUTHORIZED, r.getStatusCode());
        verify(performanceService, never()).getRoleCompliance(any(), any(), any(), any(), anyInt(), anyInt());
    }
}