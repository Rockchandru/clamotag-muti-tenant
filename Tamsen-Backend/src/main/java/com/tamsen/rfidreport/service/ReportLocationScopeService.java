package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.config.TenantContext;
import com.tamsen.rfidreport.config.TenantScope;
import com.tamsen.rfidreport.exception.CustomMessageException;
import org.springframework.jdbc.BadSqlGrammarException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Types;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;

/**
 * Report-only ownership boundary. Never uses a caller-provided client code.
 * Legacy report readers must explicitly adopt this boundary before cutover.
 */
@Service
public class ReportLocationScopeService {
    static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");
    static final int MAX_PAGE_SIZE = 100;

    // Identity comparisons deliberately require exact source spelling. The supplied
    // schema has different collations for raw main, tenant and location master tables.
    static final String VALID_OWNERSHIP = """
            FROM report_location_ownership o
            JOIN client_location_master m ON m.id = o.location_master_id
                 AND BINARY m.client_code = BINARY o.source_client_code
                 AND BINARY m.location = BINARY o.source_location
            JOIN tenants n ON n.id = o.tenant_id
                 AND BINARY n.client_code = BINARY o.source_client_code
                 AND n.status = 'ACTIVE' AND n.deleted_at IS NULL
            JOIN companies c ON c.id = o.company_id AND c.tenant_id = n.id
                 AND c.status = 'ACTIVE' AND c.deleted_at IS NULL
            JOIN branches b ON b.id = o.branch_id AND b.tenant_id = n.id
                 AND b.company_id = c.id AND b.status = 'ACTIVE' AND b.deleted_at IS NULL
            """;

    static final String SCOPE_PREDICATE = """
            WHERE o.tenant_id = :tenantId
              AND BINARY o.source_client_code = BINARY :clientCode
              AND (:companyId IS NULL OR o.company_id = :companyId)
              AND (:branchId IS NULL OR o.branch_id = :branchId)
            """;

    public record Scope(long tenantId, String clientCode, Long companyId, Long branchId, long actorId) {
        MapSqlParameterSource params() {
            return new MapSqlParameterSource("tenantId", tenantId)
                    .addValue("clientCode", clientCode)
                    .addValue("companyId", companyId, Types.BIGINT)
                    .addValue("branchId", branchId, Types.BIGINT)
                    .addValue("actorId", actorId);
        }
    }

    public record Page<T>(List<T> rows, long total, int page, int size) {}
    public record Choice(long id, String label) {}

    private final NamedParameterJdbcTemplate jdbc;
    private final AuthorizationService auth;

    public ReportLocationScopeService(NamedParameterJdbcTemplate jdbc, AuthorizationService auth) {
        this.jdbc = jdbc;
        this.auth = auth;
    }

    public Scope configurationScope(long expectedTenantId, String action) {
        if (!isConfigurationAdmin()) {
            throw denied("Only Master Admin and Tenant Super Admin can configure RFID locations.");
        }
        return resolve(expectedTenantId, null, null, action);
    }

    static boolean isConfigurationAdmin() {
        String role = TenantContext.getUserType();
        return ("MASTERADMIN".equals(role) && TenantContext.isMasterAdmin())
                || ("SUPERADMIN".equals(role) && TenantContext.isTenantSuperAdmin());
    }

    /**
     * Selected tenant is compulsory. A master global aggregate uses its own
     * bounded rollup path, not this tenant-specific raw/location scope.
     */
    public Scope resolve(long expectedTenantId, Long requestedCompany, Long requestedBranch,
                         String action) {
        return resolveWithPermission(expectedTenantId, requestedCompany, requestedBranch, "reports", action);
    }

    // Dashboard belongs to the existing Main module, not the Reports permission.
    Scope resolveDashboard(long expectedTenantId) {
        return resolveWithPermission(expectedTenantId, null, null, "main", "view");
    }

    private Scope resolveWithPermission(long expectedTenantId, Long requestedCompany, Long requestedBranch,
                                        String module, String action) {
        TenantScope selected = TenantContext.getTenantScope();
        Long actor = TenantContext.getUserId();
        if (actor == null || actor <= 0 || selected == null) {
            throw denied("Authenticated report context is missing.");
        }
        if (selected.isGlobal()) {
            throw invalid("Select a tenant before opening tenant-specific RFID locations.");
        }
        if (expectedTenantId <= 0 || !Objects.equals(selected.tenantId(), expectedTenantId)
                || !Objects.equals(TenantContext.getTenantId(), expectedTenantId)) {
            throw denied("Requested tenant does not match the authenticated tenant scope.");
        }
        auth.assertTenantAccess(expectedTenantId);
        auth.assertModulePermission(module, action);
        List<String> clientCodes = jdbc.query("""
                SELECT client_code FROM tenants
                WHERE id = :tenantId AND status = 'ACTIVE' AND deleted_at IS NULL
                """, new MapSqlParameterSource("tenantId", expectedTenantId),
                (rs, i) -> rs.getString(1));
        if (clientCodes.size() != 1 || clientCodes.get(0) == null
                || clientCodes.get(0).isBlank() || "MASTER".equalsIgnoreCase(clientCodes.get(0))
                || !clientCodes.get(0).equalsIgnoreCase(selected.clientCode())) {
            throw denied("Tenant is inactive or its client identity is not valid.");
        }

        Long company = requestedCompany;
        Long branch = requestedBranch;
        if (!isConfigurationAdmin()) {
            Long ownCompany = TenantContext.getCompanyId();
            if (ownCompany == null || (company != null && !company.equals(ownCompany))) {
                throw denied("Requested company is outside your report access.");
            }
            company = ownCompany;
            if (!"COMPANY_ADMIN".equals(TenantContext.getUserType()) || !TenantContext.isCompanyAdmin()) {
                Long ownBranch = TenantContext.getBranchId();
                if (ownBranch == null || (branch != null && !branch.equals(ownBranch))) {
                    throw denied("Requested branch is outside your report access.");
                }
                branch = ownBranch;
            }
        }

        if ((company != null && company <= 0) || (branch != null && branch <= 0)) {
            throw invalid("Company and branch IDs must be positive.");
        }
        // Resolve a requested branch only within an active tenant/company hierarchy.
        // Do not trust the company ID carried by a raw request or a stale token.
        if (branch != null) {
            List<Long> parents = jdbc.query("""
                    SELECT b.company_id FROM branches b
                    JOIN companies c ON c.id = b.company_id AND c.tenant_id = b.tenant_id
                        AND c.status = 'ACTIVE' AND c.deleted_at IS NULL
                    WHERE b.id = :branch AND b.tenant_id = :tenantId
                        AND b.status = 'ACTIVE' AND b.deleted_at IS NULL
                    """, new MapSqlParameterSource("branch", branch).addValue("tenantId", expectedTenantId),
                    (rs, i) -> rs.getLong(1));
            if (parents.size() != 1 || (company != null && !company.equals(parents.get(0)))) {
                throw denied("Branch is not in the permitted active company.");
            }
            company = parents.get(0);
        }
        if (company != null) {
            Long count = jdbc.queryForObject("""
                    SELECT COUNT(*) FROM companies
                    WHERE id = :company AND tenant_id = :tenantId
                      AND status = 'ACTIVE' AND deleted_at IS NULL
                    """, new MapSqlParameterSource("company", company).addValue("tenantId", expectedTenantId),
                    Long.class);
            if (count == null || count != 1) throw denied("Company is not in the active tenant.");
        }
        return new Scope(expectedTenantId, clientCodes.get(0), company, branch, actor);
    }

    // Probe only the approved table contract; this is never DDL.
    public boolean schemaReady() {
        try {
            jdbc.queryForList("""
                    SELECT location_master_id, tenant_id, company_id, branch_id, source_client_code,
                           source_location, verified_from, config_active, verified_by, updated_by,
                           created_at, updated_at
                    FROM report_location_ownership LIMIT 0
                    """, new MapSqlParameterSource());
            return true;
        } catch (BadSqlGrammarException ex) {
            return false;
        }
    }

    public void requireSchema() {
        if (!schemaReady()) throw new CustomMessageException(HttpStatus.SERVICE_UNAVAILABLE,
                "REPORT-CONFIG-503", "RFID ownership schema is not installed or does not match the reviewed contract.");
    }

    static void validatePage(int page, int size) {
        if (page < 0 || page > 10000 || size < 1 || size > MAX_PAGE_SIZE) {
            throw invalid("Invalid page or page size (maximum 100).");
        }
    }

    static MapSqlParameterSource pageParams(MapSqlParameterSource p, int page, int size) {
        validatePage(page, size);
        return p.addValue("limit", size).addValue("offset", (long) page * size);
    }

    static LocalDate today() {
        return LocalDate.now(BUSINESS_ZONE);
    }

    static void validateBusinessDate(LocalDate date) {
        if (date == null || date.isBefore(LocalDate.of(1000, 1, 1)) || date.isAfter(today()))
            throw invalid("Select a valid business date, not in the future.");
    }

    // These options are report-only; configuration metadata is never returned
    // to company/branch/ordinary users. Inactive config can remain in historical
    // reads, but only from its confirmed date and with currently authorized parents.
    @Transactional(readOnly = true)
    public Page<Choice> locations(long tenantId, Long companyId, Long branchId,
                                  LocalDate businessDate, boolean activeOnly, int page, int size) {
        Scope scope = resolve(tenantId, companyId, branchId, "view");
        validateBusinessDate(businessDate);
        requireSchema();
        var p = pageParams(scope.params().addValue("date", businessDate), page, size);
        String where = SCOPE_PREDICATE + " AND o.verified_from <= :date "
                + (activeOnly ? " AND o.config_active = 1 AND m.is_active = 1 " : "");
        Long total = jdbc.queryForObject("SELECT COUNT(*) " + VALID_OWNERSHIP + where, p, Long.class);
        List<Choice> rows = jdbc.query("SELECT m.id, m.location " + VALID_OWNERSHIP + where
                + " ORDER BY m.location, m.id LIMIT :limit OFFSET :offset", p,
                (rs, i) -> new Choice(rs.getLong(1), rs.getString(2)));
        return new Page<>(rows, total == null ? 0 : total, page, size);
    }

    @Transactional(readOnly = true)
    public Page<Choice> towers(long tenantId, Long companyId, Long branchId, long locationId,
                               LocalDate businessDate, boolean activeOnly, int page, int size) {
        Scope scope = resolve(tenantId, companyId, branchId, "view");
        validateBusinessDate(businessDate);
        requireSchema();
        var p = pageParams(scope.params().addValue("date", businessDate)
                .addValue("locationId", locationId), page, size);
        String where = SCOPE_PREDICATE + " AND m.id = :locationId AND o.verified_from <= :date "
                + (activeOnly ? " AND o.config_active = 1 AND m.is_active = 1 " : "");
        Long owned = jdbc.queryForObject("SELECT COUNT(*) " + VALID_OWNERSHIP + where, p, Long.class);
        if (owned == null || owned != 1) throw new CustomMessageException(HttpStatus.NOT_FOUND,
                "REPORT-LOCATION-404", "Location is unavailable in your authorized scope.");
        String join = VALID_OWNERSHIP + """
                JOIN client_location_tower_master t ON t.client_code = m.client_code
                     AND t.location = m.location
                     AND BINARY t.client_code = BINARY m.client_code
                     AND BINARY t.location = BINARY m.location
                """;
        where += activeOnly ? " AND t.is_active = 1 " : "";
        Long total = jdbc.queryForObject("SELECT COUNT(*) " + join + where, p, Long.class);
        List<Choice> rows = jdbc.query("SELECT t.id, t.tower " + join + where
                + " ORDER BY t.tower, t.id LIMIT :limit OFFSET :offset", p,
                (rs, i) -> new Choice(rs.getLong(1), rs.getString(2)));
        return new Page<>(rows, total == null ? 0 : total, page, size);
    }

    static CustomMessageException denied(String message) {
        return new CustomMessageException(HttpStatus.FORBIDDEN, "REPORT-SCOPE-403", message);
    }

    static CustomMessageException invalid(String message) {
        return new CustomMessageException(HttpStatus.BAD_REQUEST, "REPORT-CONFIG-400", message);
    }
}
