package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.config.TenantContext;
import com.tamsen.rfidreport.config.TenantScope;
import com.tamsen.rfidreport.exception.CustomMessageException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ReportLocationScopeServiceTest {
    private final NamedParameterJdbcTemplate jdbc = mock(NamedParameterJdbcTemplate.class);
    private final AuthorizationService auth = mock(AuthorizationService.class);
    private final ReportLocationScopeService service = new ReportLocationScopeService(jdbc, auth);

    @AfterEach
    void clear() { TenantContext.clear(); }

    private void login(String type, long tenant, Long company, Long branch) {
        TenantContext.setTenantScope(TenantScope.client("SYNTH", tenant));
        TenantContext.setTenantId(tenant);
        TenantContext.setUserId(99L);
        TenantContext.setUserType(type);
        TenantContext.setMasterAdmin("MASTERADMIN".equals(type));
        TenantContext.setTenantSuperAdmin("SUPERADMIN".equals(type));
        TenantContext.setCompanyAdmin("COMPANY_ADMIN".equals(type));
        TenantContext.setCompanyId(company);
        TenantContext.setBranchId(branch);
    }

    @Test
    void configurationDeniedForCompanyAdminEvenIfReportPermissionExists() {
        login("COMPANY_ADMIN", 1, 10L, null);
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(CustomMessageException.class,
                () -> service.configurationScope(1, "view")).getStatus());
        verifyNoInteractions(jdbc, auth);
    }

    @Test
    void selectedTenantCannotBeOverriddenByMasterOrTenantAdmin() {
        for (String role : List.of("MASTERADMIN", "SUPERADMIN")) {
            login(role, 1, null, null);
            assertEquals(HttpStatus.FORBIDDEN, assertThrows(CustomMessageException.class,
                    () -> service.configurationScope(2, "edit")).getStatus());
        }
        verifyNoInteractions(jdbc, auth);
    }

    @Test
    void globalMasterMustSelectTenant() {
        login("MASTERADMIN", 1, null, null);
        TenantContext.setTenantScope(TenantScope.global());
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(CustomMessageException.class,
                () -> service.configurationScope(1, "view")).getStatus());
        verifyNoInteractions(jdbc, auth);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    @Test
    void tenantAdminUsesServerResolvedCode() {
        login("SUPERADMIN", 1, null, null);
        doReturn(List.of("SYNTH")).when(jdbc).query(contains("FROM tenants"),
                any(MapSqlParameterSource.class), any(RowMapper.class));
        var scope = service.configurationScope(1, "view");
        assertEquals(1L, scope.tenantId());
        assertEquals("SYNTH", scope.clientCode());
        assertNull(scope.companyId());
        verify(auth).assertModulePermission("reports", "view");
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    @Test
    void companyCannotSelectAnotherCompany() {
        login("COMPANY_ADMIN", 1, 10L, null);
        doReturn(List.of("SYNTH")).when(jdbc).query(contains("FROM tenants"),
                any(MapSqlParameterSource.class), any(RowMapper.class));
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(CustomMessageException.class,
                () -> service.resolve(1, 11L, null, "view")).getStatus());
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    @Test
    void wrongBranchParentRejectedBeforeReadingOwnership() {
        login("COMPANY_ADMIN", 1, 10L, null);
        doReturn(List.of("SYNTH")).when(jdbc).query(contains("FROM tenants"),
                any(MapSqlParameterSource.class), any(RowMapper.class));
        doReturn(List.of(11L)).when(jdbc).query(contains("FROM branches b"),
                any(MapSqlParameterSource.class), any(RowMapper.class));
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(CustomMessageException.class,
                () -> service.resolve(1, null, 101L, "view")).getStatus());
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    @Test
    void ordinaryUserWithoutAssignedBranchFailsClosed() {
        login("USER", 1, 10L, null);
        doReturn(List.of("SYNTH")).when(jdbc).query(contains("FROM tenants"),
                any(MapSqlParameterSource.class), any(RowMapper.class));
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(CustomMessageException.class,
                () -> service.resolve(1, null, null, "view")).getStatus());
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    @Test
    void branchUserIsBoundToAuthenticatedBranch() {
        login("BRANCH_MANAGER", 1, 10L, 100L);
        doReturn(List.of("SYNTH")).when(jdbc).query(contains("FROM tenants"),
                any(MapSqlParameterSource.class), any(RowMapper.class));
        doReturn(List.of(10L)).when(jdbc).query(contains("FROM branches b"),
                any(MapSqlParameterSource.class), any(RowMapper.class));
        when(jdbc.queryForObject(contains("FROM companies"), any(MapSqlParameterSource.class), eq(Long.class)))
                .thenReturn(1L);
        var scope = service.resolve(1, null, null, "view");
        assertEquals(10L, scope.companyId());
        assertEquals(100L, scope.branchId());
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(CustomMessageException.class,
                () -> service.resolve(1, 10L, 101L, "view")).getStatus());
    }
    @SuppressWarnings({"unchecked", "rawtypes"})
    @Test
    void dashboardUsesMainPermissionAndAuthenticatedCompanyBranch() {
        login("BRANCH_MANAGER", 1, 10L, 100L);
        doReturn(List.of("SYNTH")).when(jdbc).query(contains("FROM tenants"),
                any(MapSqlParameterSource.class), any(RowMapper.class));
        doReturn(List.of(10L)).when(jdbc).query(contains("FROM branches b"),
                any(MapSqlParameterSource.class), any(RowMapper.class));
        when(jdbc.queryForObject(contains("FROM companies"), any(MapSqlParameterSource.class), eq(Long.class)))
                .thenReturn(1L);
        var scope = service.resolveDashboard(1);
        assertEquals(10L, scope.companyId());
        assertEquals(100L, scope.branchId());
        verify(auth).assertModulePermission("main", "view");
        verify(auth, never()).assertModulePermission("reports", "view");
    }
}
