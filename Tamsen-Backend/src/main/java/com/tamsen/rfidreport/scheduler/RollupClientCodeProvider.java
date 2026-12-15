package com.tamsen.rfidreport.scheduler;

import com.tamsen.rfidreport.repository.TenantRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * RollupClientCodeProvider
 *
 * Single shared source of client codes for every dashboard/performance rollup
 * scheduler.
 *
 * Strategy (PRODUCTION FIX - 2026-09-28):
 *
 *  - PRIMARY: the multi-tenant system's canonical source - the `tenants`
 *    table. Only ACTIVE, non-deleted tenants with a valid, non-blank,
 *    non-MASTER `client_code` are returned (see
 *    TenantRepository.findAllActiveClientCodes()).
 *
 *  - LEGACY FALLBACK (union): `Client_Details` still holds older clients
 *    (e.g. client codes 1002..1007) that predate the `tenants` table. They
 *    carry legitimate dashboard/performance derived data and, in some cases,
 *    live `Main` punch data, yet have no `tenants` row. To avoid silently
 *    dropping those clients the legacy codes are UNION-ed with the tenant
 *    codes.
 *
 * The union is de-duplicated and sanitised so a scheduler never runs the same
 * client twice and never treats MASTER as a tenant.
 *
 * This guarantees a newly created ACTIVE tenant is automatically picked up by
 * rollup scheduling without any manual `Client_Details` maintenance.
 */
@Component
public class RollupClientCodeProvider {

    private static final Logger logger = LoggerFactory.getLogger(RollupClientCodeProvider.class);

    private final TenantRepository tenantRepository;
    private final JdbcTemplate     jdbcTemplate;

    public RollupClientCodeProvider(TenantRepository tenantRepository,
                                    JdbcTemplate jdbcTemplate) {
        this.tenantRepository = tenantRepository;
        this.jdbcTemplate     = jdbcTemplate;
    }

    /**
     * Returns the deduplicated, sorted list of client codes scheduling should
     * roll up: ACTIVE tenants (canonical) UNION legacy Client_Details codes.
     *
     * Null/blank values, MASTER and duplicates are filtered out.
     */
    public List<String> clientCodes() {
        Set<String> codes = new LinkedHashSet<>();

        for (String tenantClient : tenantRepository.findAllActiveClientCodes()) {
            if (isUsableClient(tenantClient)) {
                codes.add(tenantClient.trim());
            }
        }

        for (String legacyClient : fetchLegacyClientDetails()) {
            if (isUsableClient(legacyClient)) {
                codes.add(legacyClient.trim());
            }
        }

        List<String> sorted = new ArrayList<>(codes);
        Collections.sort(sorted);
        return sorted;
    }

    private boolean isUsableClient(String code) {
        if (code == null || code.trim().isEmpty()) return false;
        return !"MASTER".equalsIgnoreCase(code.trim());
    }

    private List<String> fetchLegacyClientDetails() {
        try {
            return jdbcTemplate.queryForList(
                    "SELECT client_code FROM Client_Details " +
                            "WHERE client_code IS NOT NULL AND TRIM(client_code) != ''",
                    String.class
            );
        } catch (Exception ex) {
            logger.error("Could not fetch legacy Client_Details codes for rollup: {}", ex.getMessage());
            return Collections.emptyList();
        }
    }
}