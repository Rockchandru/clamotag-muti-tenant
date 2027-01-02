package com.tamsen.rfidreport.config;

import com.tamsen.rfidreport.exception.CustomMessageException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import static org.junit.jupiter.api.Assertions.*;

class DashboardAccessTest {
    @AfterEach void clear() { TenantContext.clear(); }

    @Test void missingScopeDenied() {
        assertEquals(HttpStatus.UNAUTHORIZED, assertThrows(CustomMessageException.class,
                () -> DashboardAccess.requireTenantWide(null)).getStatus());
    }
    @Test void globalMasterCannotUseQueryToSelectTenant() {
        TenantContext.setMasterAdmin(true);
        TenantContext.setTenantScope(TenantScope.global());
        assertNull(DashboardAccess.requireTenantWide("MASTER"));
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(CustomMessageException.class,
                () -> DashboardAccess.requireTenantWide("TENANT-X")).getStatus());
    }
    @Test void selectedMasterAndSuperAdminUseAuthenticatedClient() {
        TenantContext.setTenantScope(TenantScope.client("TENANT-X", 1L));
        TenantContext.setMasterAdmin(true);
        assertEquals("TENANT-X", DashboardAccess.requireTenantWide(null));
        TenantContext.setMasterAdmin(false);
        TenantContext.setTenantSuperAdmin(true);
        assertEquals("TENANT-X", DashboardAccess.requireTenantWide("tenant-x"));
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(CustomMessageException.class,
                () -> DashboardAccess.requireTenantWide("TENANT-Y")).getStatus());
    }
    @Test void restrictedClientNeverReceivesTenantWideData() {
        TenantContext.setTenantScope(TenantScope.client("TENANT-X", 1L));
        TenantContext.setCompanyAdmin(true);
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(CustomMessageException.class,
                () -> DashboardAccess.requireTenantWide("TENANT-X")).getStatus());
        TenantContext.setCompanyAdmin(false);
        TenantContext.setBranchManager(true);
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(CustomMessageException.class,
                () -> DashboardAccess.requireTenantWide(null)).getStatus());
    }
}
