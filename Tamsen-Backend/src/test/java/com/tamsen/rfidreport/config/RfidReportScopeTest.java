package com.tamsen.rfidreport.config;

import com.tamsen.rfidreport.repository.TenantRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RfidReportScopeTest {

    private final TenantRepository tenantRepository = mock(TenantRepository.class);
    private final RfidReportScope resolver = new RfidReportScope(tenantRepository);

    @AfterEach
    void clearContext() {
        TenantContext.clear();
    }

    @Test
    void masterGlobalUsesOnlyActiveRealClientCodes() {
        TenantContext.setMasterAdmin(true);
        TenantContext.setTenantScope(TenantScope.global());
        when(tenantRepository.findAllActiveClientCodes())
                .thenReturn(List.of("1001", "MASTER", "1002", "1001"));

        RfidReportScope.Resolved scope = resolver.resolve();

        assertTrue(scope.global());
        assertEquals("GLOBAL_SCOPE", scope.mode());
        assertEquals(List.of("1001", "1002"), scope.clientCodes());
    }

    @Test
    void masterSelectedTenantUsesOnlySelectedClient() {
        TenantContext.setMasterAdmin(true);
        TenantContext.setTenantScope(TenantScope.client("1001", 6L));

        RfidReportScope.Resolved scope = resolver.resolve();

        assertFalse(scope.global());
        assertEquals(List.of("1001"), scope.clientCodes());
        verifyNoInteractions(tenantRepository);
    }

    @Test
    void tenantAccountUsesJwtResolvedClientScope() {
        TenantContext.setMasterAdmin(false);
        TenantContext.setTenantScope(TenantScope.client("1001", 6L));

        assertEquals(List.of("1001"), resolver.resolve().clientCodes());
        verifyNoInteractions(tenantRepository);
    }

    @Test
    void nonMasterCannotReachGlobalScope() {
        TenantContext.setMasterAdmin(false);
        TenantContext.setTenantScope(TenantScope.global());

        assertThrows(RuntimeException.class, resolver::resolve);
        verifyNoInteractions(tenantRepository);
    }
}
