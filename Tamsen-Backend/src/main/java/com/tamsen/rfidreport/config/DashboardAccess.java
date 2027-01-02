package com.tamsen.rfidreport.config;

import com.tamsen.rfidreport.exception.CustomMessageException;
import org.springframework.http.HttpStatus;

/** Only RFID dashboard controllers use this guard; background rollups are unaffected. */
public final class DashboardAccess {
    private DashboardAccess() {}

    public static boolean isTenantWideAdmin() {
        return TenantContext.isMasterAdmin() || TenantContext.isTenantSuperAdmin();
    }

    /** The existing client-wide rollup is not safe for company/branch identities. */
    public static String requireTenantWide(String requestedClient) {
        TenantScope scope = TenantContext.getTenantScope();
        if (scope == null) {
            throw new CustomMessageException(HttpStatus.UNAUTHORIZED, "DASHBOARD-401",
                    "Authenticated dashboard scope is required.");
        }
        String requested = requestedClient == null ? "" : requestedClient.trim();
        if (scope.isGlobal()) {
            if (!TenantContext.isMasterAdmin()
                    || (!requested.isEmpty() && !"MASTER".equalsIgnoreCase(requested))) {
                throw denied();
            }
            return null;
        }
        String client = scope.clientCode();
        if (client == null || client.isBlank() || "MASTER".equalsIgnoreCase(client)
                || (!requested.isEmpty() && !client.equalsIgnoreCase(requested))) {
            throw denied();
        }
        if (!isTenantWideAdmin()) {
            throw new CustomMessageException(HttpStatus.FORBIDDEN, "DASHBOARD-SCOPE-403",
                    "This tenant-wide dashboard metric is unavailable for company/branch accounts. Use the scoped dashboard.");
        }
        return client;
    }

    private static CustomMessageException denied() {
        return new CustomMessageException(HttpStatus.FORBIDDEN, "DASHBOARD-SCOPE-403",
                "Requested dashboard scope is not authorized.");
    }
}
