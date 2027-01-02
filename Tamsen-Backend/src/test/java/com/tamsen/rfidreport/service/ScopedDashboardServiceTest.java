package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.config.TenantContext;
import com.tamsen.rfidreport.config.TenantScope;
import com.tamsen.rfidreport.exception.CustomMessageException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ScopedDashboardServiceTest {
    private final ReportLocationScopeService scopes = mock(ReportLocationScopeService.class);
    private final NamedParameterJdbcTemplate jdbc = mock(NamedParameterJdbcTemplate.class);
    private final ScopedDashboardService service = new ScopedDashboardService(scopes, jdbc);
    private final LocalDate today = ReportLocationScopeService.today();
    @AfterEach void clear() { TenantContext.clear(); }

    @Test void masterCannotCallRestrictedDashboard() {
        TenantContext.setMasterAdmin(true);
        TenantContext.setTenantScope(TenantScope.global());
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(CustomMessageException.class,
                () -> service.read(today, today, 0, 10)).getStatus());
        verifyNoInteractions(scopes, jdbc);
    }
    @Test void unboundedWindowDeniedBeforeQuery() {
        TenantContext.setTenantScope(TenantScope.client("TEST-A", 1L));
        assertThrows(IllegalArgumentException.class, () -> service.read(today.minusDays(31), today, 0, 10));
        verifyNoInteractions(scopes, jdbc);
    }
    @Test void missingCompanyNeverBecomesAllTenant() {
        TenantContext.setTenantScope(TenantScope.client("TEST-A", 1L));
        when(scopes.resolveDashboard(1L)).thenReturn(new ReportLocationScopeService.Scope(1, "TEST-A", null, null, 10));
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(CustomMessageException.class,
                () -> service.read(today, today, 0, 10)).getStatus());
        verifyNoInteractions(jdbc);
    }
    @Test void permissionDenialDoesNotTouchRawTables() {
        TenantContext.setTenantScope(TenantScope.client("TEST-A", 1L));
        when(scopes.resolveDashboard(1L)).thenThrow(ReportLocationScopeService.denied("Denied"));
        assertThrows(CustomMessageException.class, () -> service.read(today, today, 0, 10));
        verifyNoInteractions(jdbc);
    }
}
