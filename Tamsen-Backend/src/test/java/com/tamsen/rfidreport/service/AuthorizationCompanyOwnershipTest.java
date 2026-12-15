package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.config.TenantContext;
import com.tamsen.rfidreport.exception.CustomMessageException;
import com.tamsen.rfidreport.model.Company;
import com.tamsen.rfidreport.repository.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AuthorizationCompanyOwnershipTest {
    private final CompanyRepository companies = mock(CompanyRepository.class);
    private final AuthorizationService service = new AuthorizationService(
            mock(TenantRepository.class), companies, mock(BranchRepository.class), mock(RoleRepository.class));

    @AfterEach void clearContext() { TenantContext.clear(); }

    @Test void superAdminCannotCombineOwnTenantWithAnotherCompany() {
        TenantContext.setTenantId(3L);
        TenantContext.setTenantSuperAdmin(true);
        when(companies.findActiveByIdAndTenantId(4L, 3L)).thenReturn(Optional.empty());
        assertThrows(CustomMessageException.class, () -> service.assertCompanyAccess(3L, 4L));
    }

    @Test void superAdminCanAccessOwnCompany() {
        TenantContext.setTenantId(3L);
        TenantContext.setTenantSuperAdmin(true);
        when(companies.findActiveByIdAndTenantId(3L, 3L)).thenReturn(Optional.of(new Company()));
        assertDoesNotThrow(() -> service.assertCompanyAccess(3L, 3L));
    }

    @Test void foreignTenantRejectedBeforeCompanyLookup() {
        TenantContext.setTenantId(3L);
        TenantContext.setTenantSuperAdmin(true);
        assertThrows(CustomMessageException.class, () -> service.assertCompanyAccess(4L, 4L));
        verifyNoInteractions(companies);
    }

    @Test void userStillCannotAccessAnotherCompanyInsideOwnTenant() {
        TenantContext.setTenantId(3L);
        TenantContext.setCompanyId(3L);
        when(companies.findActiveByIdAndTenantId(5L, 3L)).thenReturn(Optional.of(new Company()));
        assertThrows(CustomMessageException.class, () -> service.assertCompanyAccess(3L, 5L));
    }
}
