package com.tamsen.rfidreport.config;

import com.tamsen.rfidreport.exception.CustomMessageException;
import com.tamsen.rfidreport.repository.TenantRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.util.List;

/** Resolves the authenticated tenant scope for RFID report reads. */
@Component
public class RfidReportScope {

    private final TenantRepository tenantRepository;

    public RfidReportScope(TenantRepository tenantRepository) {
        this.tenantRepository = tenantRepository;
    }

    public Resolved resolve() {
        TenantScope scope = TenantContext.getTenantScope();
        if (scope == null) {
            throw invalidScope();
        }

        if (scope.isGlobal()) {
            if (!TenantContext.isMasterAdmin()) {
                throw new CustomMessageException(HttpStatus.FORBIDDEN,
                        "REPORT-SCOPE-403", "Global report scope is restricted to MASTERADMIN");
            }
            List<String> clientCodes = tenantRepository.findAllActiveClientCodes().stream()
                    .filter(code -> code != null && !code.isBlank())
                    .filter(code -> !TenantScopeResolver.MASTER_MARKER.equalsIgnoreCase(code))
                    .distinct()
                    .toList();
            return new Resolved(true, clientCodes);
        }

        String clientCode = scope.clientCode();
        if (clientCode == null || clientCode.isBlank()
                || TenantScopeResolver.MASTER_MARKER.equalsIgnoreCase(clientCode)) {
            throw invalidScope();
        }
        return new Resolved(false, List.of(clientCode));
    }

    private CustomMessageException invalidScope() {
        return new CustomMessageException(HttpStatus.UNAUTHORIZED,
                "REPORT-SCOPE-401", "A valid tenant scope is required");
    }

    public record Resolved(boolean global, List<String> clientCodes) {
        public String mode() {
            return global ? "GLOBAL_SCOPE" : "CLIENT_SCOPE";
        }
    }
}
