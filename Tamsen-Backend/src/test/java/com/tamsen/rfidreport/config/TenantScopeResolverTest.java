package com.tamsen.rfidreport.config;

import com.tamsen.rfidreport.model.Tenant;
import com.tamsen.rfidreport.repository.TenantRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TenantScopeResolverTest {

    private final TenantRepository tenantRepository = mock(TenantRepository.class);
    private final TenantScopeResolver resolver = new TenantScopeResolver(tenantRepository);

    @AfterEach
    void clearContext() {
        TenantContext.clear();
    }

    @Test
    void masterWithoutSelectionGetsGlobalScope() {
        TenantScope scope = resolver.resolve("MASTERADMIN", "MASTER", null, null);

        assertTrue(scope.isGlobal());
        assertNull(scope.clientCode());
        verifyNoInteractions(tenantRepository);
    }

    @Test
    void masterMarkerIsNeverUsedAsTenantFilter() {
        TenantScope scope = resolver.resolve("MASTERADMIN", "MASTER", null, "MASTER");

        assertTrue(scope.isGlobal());
        assertNull(scope.clientCode());
        verifyNoInteractions(tenantRepository);
    }

    @Test
    void masterSelectionIsValidatedAndScopedDynamically() {
        Tenant tenant = new Tenant();
        tenant.setId(42L);
        tenant.setClientCode("NEW-2040");
        when(tenantRepository.findActiveByClientCode("NEW-2040")).thenReturn(Optional.of(tenant));

        TenantScope scope = resolver.resolve("MASTERADMIN", "MASTER", null, "NEW-2040");

        assertFalse(scope.isGlobal());
        assertEquals("NEW-2040", scope.clientCode());
        assertEquals(42L, scope.tenantId());
    }

    @Test
    void superAdminCannotOverrideJwtTenant() {
        assertThrows(SecurityException.class,
                () -> resolver.resolve("SUPERADMIN", "1001", 1L, "1002"));
    }

    @Test
    void userCannotOverrideJwtTenant() {
        assertThrows(SecurityException.class,
                () -> resolver.resolve("USER", "1001", 1L, "1002"));
    }

    @Test
    void tenantBoundAccountUsesOnlyJwtClient() {
        TenantScope scope = resolver.resolve("USER", "1001", 1L, null);

        assertEquals("1001", scope.clientCode());
        assertEquals(1L, scope.tenantId());
        verifyNoInteractions(tenantRepository);
    }
}
