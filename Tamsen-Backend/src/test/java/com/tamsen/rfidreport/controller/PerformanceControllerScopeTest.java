package com.tamsen.rfidreport.controller;

import com.tamsen.rfidreport.config.TenantContext;
import com.tamsen.rfidreport.config.TenantScope;
import com.tamsen.rfidreport.dto.PagedResponse;
import com.tamsen.rfidreport.dto.StaffPerformanceDTO;
import com.tamsen.rfidreport.dto.RoleComplianceDTO;
import com.tamsen.rfidreport.service.MasterDashboardPerformanceService;
import com.tamsen.rfidreport.service.PerformanceService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PerformanceControllerScopeTest {
    @Mock private PerformanceService performanceService;
    @Mock private MasterDashboardPerformanceService masterPerformanceService;
    @InjectMocks private PerformanceController controller;

    private final LocalDate to = LocalDate.now(java.time.ZoneId.of("Asia/Kolkata"));
    private final LocalDate from = to.minusDays(29);

    @AfterEach void clearContext() { TenantContext.clear(); }

    private void masterGlobal() {
        TenantContext.setMasterAdmin(true);
        TenantContext.setTenantScope(TenantScope.global());
    }

    private <T> PagedResponse<T> result(List<T> data) {
        return new PagedResponse<>(from.toString(), to.toString(), "ALL", 1, 10,
                data.size(), new PagedResponse.OverallSummary(), data);
    }

    @Test void masterGlobalTopUsesOnlyDedicatedRollupPath() {
        masterGlobal();
        var expected = result(List.of(new StaffPerformanceDTO()));
        when(masterPerformanceService.staff(from, to, null, 1, 10, true)).thenReturn(expected);
        ResponseEntity<?> r = controller.getTopPerformingStaff(null, null, from, to, "All", null, 1, 10);
        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertSame(expected, r.getBody());
        verifyNoInteractions(performanceService);
    }

    @Test void masterGlobalLowUsesOnlyDedicatedRollupPath() {
        masterGlobal();
        var expected = result(List.of(new StaffPerformanceDTO()));
        when(masterPerformanceService.staff(from, to, "SITE-X", 1, 10, false)).thenReturn(expected);
        ResponseEntity<?> r = controller.getLowPerformingStaff(null, null, from, to, "SITE-X", null, 1, 10);
        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertSame(expected, r.getBody());
        verifyNoInteractions(performanceService);
    }

    @Test void masterGlobalComplianceUsesOnlyDedicatedRollupPath() {
        masterGlobal();
        var expected = result(List.of(new RoleComplianceDTO()));
        when(masterPerformanceService.compliance(from, to, null, 1, 10)).thenReturn(expected);
        ResponseEntity<?> r = controller.getRoleCompliance(null, null, from, to, null, null, 1, 10);
        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertSame(expected, r.getBody());
        verifyNoInteractions(performanceService);
    }

    @Test void masterSelectedTenantKeepsExistingScopedService() {
        TenantContext.setMasterAdmin(true);
        TenantContext.setTenantScope(TenantScope.client("TEST-A", 1L));
        var expected = result(List.<StaffPerformanceDTO>of());
        when(performanceService.getTopPerformingStaff(from, to, null, "TEST-A", 1, 10)).thenReturn(expected);
        ResponseEntity<?> r = controller.getTopPerformingStaff(null, null, from, to, null, null, 1, 10);
        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertSame(expected, r.getBody());
        verifyNoInteractions(masterPerformanceService);
    }

    @Test void tenantUsesOwnClientScopeAndExistingService() {
        TenantContext.setTenantSuperAdmin(true);
        TenantContext.setTenantScope(TenantScope.client("TEST-A", 1L));
        var expected = result(List.<RoleComplianceDTO>of());
        when(performanceService.getRoleCompliance(from, to, "SITE-X", "TEST-A", 2, 10)).thenReturn(expected);
        ResponseEntity<?> r = controller.getRoleCompliance(null, null, from, to, "SITE-X", "TEST-A", 2, 10);
        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertSame(expected, r.getBody());
        verifyNoInteractions(masterPerformanceService);
    }

    @Test void restrictedRolesCannotReadMixedTenantPerformance() {
        TenantContext.setTenantScope(TenantScope.client("TEST-A", 1L));
        TenantContext.setCompanyAdmin(true);
        assertEquals(HttpStatus.FORBIDDEN, controller.getTopPerformingStaff(
                null, null, from, to, null, "TEST-A", 1, 10).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, controller.getLowPerformingStaff(
                null, null, from, to, "SITE-X", null, 1, 10).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, controller.getRoleCompliance(
                null, null, from, to, null, null, 1, 10).getStatusCode());
        verifyNoInteractions(performanceService, masterPerformanceService);
    }

    @Test void tenantCannotOverrideClientOrUseGlobalScope() {
        TenantContext.setTenantScope(TenantScope.client("TEST-A", 1L));
        assertEquals(HttpStatus.FORBIDDEN, controller.getTopPerformingStaff(
                null, null, from, to, null, "TEST-B", 1, 10).getStatusCode());
        TenantContext.setTenantScope(TenantScope.global());
        assertEquals(HttpStatus.FORBIDDEN, controller.getLowPerformingStaff(
                null, null, from, to, null, null, 1, 10).getStatusCode());
        verifyNoInteractions(performanceService, masterPerformanceService);
    }

    @Test void globalQueryParameterCannotChangeAuthenticatedScope() {
        masterGlobal();
        assertEquals(HttpStatus.FORBIDDEN, controller.getTopPerformingStaff(
                null, null, from, to, null, "TEST-A", 1, 10).getStatusCode());
        verifyNoInteractions(performanceService, masterPerformanceService);
    }

    @Test void missingScopeIsUnauthorized() {
        assertEquals(HttpStatus.UNAUTHORIZED, controller.getRoleCompliance(
                null, null, from, to, null, null, 1, 10).getStatusCode());
        verifyNoInteractions(performanceService, masterPerformanceService);
    }
}
