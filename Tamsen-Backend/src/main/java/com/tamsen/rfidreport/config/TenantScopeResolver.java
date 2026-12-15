package com.tamsen.rfidreport.config;

import com.tamsen.rfidreport.model.Tenant;
import com.tamsen.rfidreport.repository.TenantRepository;
import org.springframework.stereotype.Component;

/** Central authority for converting authenticated identity into data scope. */
@Component
public class TenantScopeResolver {
    public static final String MASTER_MARKER = "MASTER";
    public static final String SCOPE_ATTRIBUTE = "tenantScope";
    public static final String CLIENT_ATTRIBUTE = "clientCode";
    public static final String SELECTED_CLIENT_HEADER = "X-Client-Code";

    private final TenantRepository tenantRepository;

    public TenantScopeResolver(TenantRepository tenantRepository) {
        this.tenantRepository = tenantRepository;
    }

    public TenantScope resolve(String userType, String jwtClientCode, Long jwtTenantId,
                               String selectedClientCode) {
        String identityType = userType == null ? "" : userType.trim().toUpperCase();
        String selected = normalizeClient(selectedClientCode);

        if ("MASTERADMIN".equals(identityType)) {
            if (selected == null || MASTER_MARKER.equalsIgnoreCase(selected)) {
                return TenantScope.global();
            }
            Tenant tenant = tenantRepository.findActiveByClientCode(selected)
                    .orElseThrow(() -> new IllegalArgumentException(
                            "Unknown or inactive tenant clientCode: " + selected));
            return TenantScope.client(tenant.getClientCode(), tenant.getId());
        }

        String authenticatedClient = normalizeClient(jwtClientCode);
        if (authenticatedClient == null || MASTER_MARKER.equalsIgnoreCase(authenticatedClient)) {
            throw new SecurityException("Tenant-bound account is missing a valid clientCode");
        }
        if (selected != null && !authenticatedClient.equalsIgnoreCase(selected)) {
            throw new SecurityException("Cross-tenant clientCode override is forbidden");
        }
        return TenantScope.client(authenticatedClient, jwtTenantId);
    }

    public TenantScope currentScope() {
        TenantScope scope = TenantContext.getTenantScope();
        if (scope == null) throw new SecurityException("Authenticated tenant scope is missing");
        return scope;
    }

    public String currentClientCodeOrNull() {
        return currentScope().clientCode();
    }

    public boolean canAccessClient(String resourceClientCode) {
        TenantScope scope = currentScope();
        if (scope.isGlobal()) return true;
        return resourceClientCode != null
                && scope.clientCode().equalsIgnoreCase(resourceClientCode.trim());
    }

    /** Resolve and validate the tenant for a create/write payload. */
    public String resolveWriteClientCode(String requestedClientCode) {
        TenantScope scope = currentScope();
        if (!scope.isGlobal()) {
            if (requestedClientCode != null && !requestedClientCode.isBlank()
                    && !scope.clientCode().equalsIgnoreCase(requestedClientCode.trim())) {
                throw new SecurityException("Cross-tenant clientCode override is forbidden");
            }
            return scope.clientCode();
        }

        String requested = normalizeClient(requestedClientCode);
        if (requested == null || MASTER_MARKER.equalsIgnoreCase(requested)) {
            throw new IllegalArgumentException(
                    "A real tenant clientCode is required for a system-wide create operation");
        }
        return tenantRepository.findActiveByClientCode(requested)
                .map(Tenant::getClientCode)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Unknown or inactive tenant clientCode: " + requested));
    }

    private String normalizeClient(String value) {
        if (value == null || value.isBlank()) return null;
        return value.trim();
    }
}
