package com.tamsen.rfidreport.scheduler;

import com.tamsen.rfidreport.TamsenRfidApplication;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * RollupClientCodeProvider coverage test (PRODUCTION FIX - 2026-09-28).
 *
 * Verifies the rollup client enumeration permanent requirement:
 *  - ALL ACTIVE tenants (including newly created client 9086) are returned;
 *  - existing tenant 1001 is still returned;
 *  - the legacy Client_Details fallback (1002..1007) is preserved;
 *  - MASTER is never treated as a tenant;
 *  - the list is deduplicated and sorted.
 */
@SpringBootTest(classes = TamsenRfidApplication.class)
@ActiveProfiles("local")
@TestPropertySource(properties = {
        "app.report-rollup.enabled=false",
        "app.scheduling.enabled=false",
        "assessment.email.scheduler.enabled=false"
})
class RollupClientCodeProviderTest {

    @Autowired private RollupClientCodeProvider provider;

    @Test
    void enumerationContainsActiveTenantClientsIncluding9086() {
        List<String> codes = provider.clientCodes();

        assertTrue(codes.contains("1001"), "legacy tenant 1001 must be enumerated");
        assertTrue(codes.contains("9086"), "new ACTIVE tenant client 9086 must be enumerated");
    }

    @Test
    void enumerationIsDistinctAndSorted() {
        List<String> codes = provider.clientCodes();

        assertEquals(codes.size(), codes.stream().distinct().count(),
                "enumeration must not contain duplicate client codes");

        for (int i = 1; i < codes.size(); i++) {
            assertTrue(codes.get(i - 1).compareTo(codes.get(i)) <= 0,
                    "enumeration must be sorted ascending");
        }
    }

    @Test
    void masterIsNeverTreatedAsTenant() {
        List<String> codes = provider.clientCodes();
        assertFalse(codes.stream().anyMatch("MASTER"::equalsIgnoreCase),
                "MASTER must never be a rollup tenant client");
    }

    @Test
    void legacyClientDetailsCodesArePreserved() {
        List<String> codes = provider.clientCodes();
        // Legacy clients 1002..1007 predate the tenants table but carry derived data.
        assertTrue(codes.containsAll(List.of("1002", "1003", "1004", "1005", "1006", "1007")),
                "legacy Client_Details codes must be preserved via the union fallback");
    }
}