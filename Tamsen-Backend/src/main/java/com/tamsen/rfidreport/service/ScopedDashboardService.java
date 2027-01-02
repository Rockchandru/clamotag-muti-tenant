package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.config.DashboardAccess;
import com.tamsen.rfidreport.config.TenantContext;
import com.tamsen.rfidreport.config.TenantScope;
import com.tamsen.rfidreport.exception.CustomMessageException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * Read-only dashboard for restricted accounts. Tenant aggregates and the mixed
 * employee/day performance rollup are deliberately never read here.
 */
@Service
public class ScopedDashboardService {
    static final int MAX_DAYS = 31;
    static final String PERMITTED = """
            WITH permitted AS (
                SELECT m.id AS location_id, m.location, o.source_client_code, o.verified_from
            """ + ReportLocationScopeService.VALID_OWNERSHIP
            + ReportLocationScopeService.SCOPE_PREDICATE + """
                  AND o.verified_from <= :toDate
            )
            """;
    // Coarse indexable equality plus exact binary source identity, independently for every event.
    // Never fall back to the latest day if the requested business date has no punches.
    static final String EVENT_JOIN = """
            JOIN main e ON e.client_code = CONVERT(:clientCode USING utf8) COLLATE utf8_unicode_ci
                       AND e.location = CONVERT(p.location USING utf8) COLLATE utf8_unicode_ci
                       AND BINARY e.client_code = BINARY p.source_client_code
                       AND BINARY e.location = BINARY p.location
                       AND e.date BETWEEN :fromDate AND :toDate
                       AND e.date >= p.verified_from
            """;
    static final String TOTALS = PERMITTED + """
            SELECT COUNT(*) AS punches,
                   COUNT(DISTINCT CASE WHEN TRIM(e.employee_no) <> ''
                       THEN BINARY TRIM(e.employee_no) END) AS punching_staff
            FROM permitted p
            """ + EVENT_JOIN;
    // The existing deployed-unit table is inventory, not telemetry. Use its most
    // recent verified snapshot on or before the report end. Do not invent status.
    static final String DEVICES = """
            , device_latest AS (
                SELECT p.location_id, MAX(DATE(a.created_at)) AS snapshot_date
                FROM permitted p
                JOIN activeunits_table a ON a.client_code = :clientCode
                     AND BINARY a.client_code = BINARY p.source_client_code
                     AND BINARY a.location = BINARY p.location
                     AND a.created_at >= p.verified_from
                     AND a.created_at < DATE_ADD(:toDate, INTERVAL 1 DAY)
                GROUP BY p.location_id
            ), device_counts AS (
                SELECT p.location_id, d.snapshot_date, SUM(a.no_of_devices) AS devices
                FROM permitted p
                JOIN device_latest d ON d.location_id = p.location_id
                JOIN activeunits_table a ON a.client_code = :clientCode
                     AND BINARY a.client_code = BINARY p.source_client_code
                     AND BINARY a.location = BINARY p.location
                     AND a.created_at >= d.snapshot_date
                     AND a.created_at < DATE_ADD(d.snapshot_date, INTERVAL 1 DAY)
                GROUP BY p.location_id, d.snapshot_date
            )
            """;
    static final String COVERAGE = PERMITTED + DEVICES + """
            SELECT (SELECT COUNT(*) FROM permitted) AS locations,
                   COUNT(devices) AS locations_with_snapshot, SUM(devices) AS devices
            FROM device_counts
            """;
    static final String PAGE = PERMITTED + DEVICES + """
            , page_locations AS (
                SELECT * FROM permitted ORDER BY location, location_id LIMIT :limit OFFSET :offset
            ), location_punches AS (
                SELECT p.location_id, COUNT(*) AS punches,
                       COUNT(DISTINCT CASE WHEN TRIM(e.employee_no) <> ''
                         THEN BINARY TRIM(e.employee_no) END) AS punching_staff
                FROM page_locations p
            """ + EVENT_JOIN + """
                GROUP BY p.location_id
            )
            SELECT p.location_id, p.location, p.verified_from,
                   COALESCE(ep.punches, 0) AS punches,
                   COALESCE(ep.punching_staff, 0) AS punching_staff,
                   d.devices, d.snapshot_date
            FROM page_locations p
            LEFT JOIN location_punches ep ON ep.location_id = p.location_id
            LEFT JOIN device_counts d ON d.location_id = p.location_id
            ORDER BY p.location, p.location_id
            """;

    private final ReportLocationScopeService scopes;
    private final NamedParameterJdbcTemplate jdbc;

    public ScopedDashboardService(ReportLocationScopeService scopes, NamedParameterJdbcTemplate jdbc) {
        this.scopes = scopes;
        this.jdbc = jdbc;
    }

    public record LocationRow(long id, String location, LocalDate verifiedFrom, long punches,
                              long punchingStaff, Long devices, LocalDate snapshotDate) {}
    public record Dashboard(LocalDate from, LocalDate to, long locations, long punches,
                            long punchingStaff, Long configuredDevices, long locationsWithSnapshot,
                            List<LocationRow> rows, int page, int size) {}
    private record PunchTotals(long punches, long staff) {}
    private record Coverage(long locations, long snapshots, Long devices) {}

    @Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public Dashboard read(LocalDate from, LocalDate to, int page, int size) {
        TenantScope tenant = TenantContext.getTenantScope();
        if (tenant == null || tenant.isGlobal() || tenant.tenantId() == null
                || DashboardAccess.isTenantWideAdmin()) {
            throw new CustomMessageException(HttpStatus.FORBIDDEN, "DASHBOARD-SCOPE-403",
                    "A restricted authenticated tenant account is required.");
        }
        LocalDate start = from == null ? ReportLocationScopeService.today() : from;
        LocalDate end = to == null ? start : to;
        ReportLocationScopeService.validateBusinessDate(start);
        ReportLocationScopeService.validateBusinessDate(end);
        if (start.isAfter(end) || ChronoUnit.DAYS.between(start, end) + 1 > MAX_DAYS) {
            throw new IllegalArgumentException("Select a date range of up to " + MAX_DAYS + " days.");
        }
        ReportLocationScopeService.validatePage(page, size);
        var scope = scopes.resolveDashboard(tenant.tenantId());
        // Defense in depth: an absent company/branch never means tenant-wide.
        if (scope.companyId() == null) throw ReportLocationScopeService.denied("Company scope is required.");
        scopes.requireSchema();
        var params = ReportLocationScopeService.pageParams(scope.params()
                .addValue("fromDate", java.sql.Date.valueOf(start))
                .addValue("toDate", java.sql.Date.valueOf(end)), page, size);
        Coverage coverage = jdbc.queryForObject(COVERAGE, params, (rs, i) ->
                new Coverage(rs.getLong("locations"), rs.getLong("locations_with_snapshot"),
                        rs.getObject("devices", Long.class)));
        if (coverage == null) throw new IllegalStateException("Dashboard coverage is unavailable");
        if (coverage.locations() == 0) {
            return new Dashboard(start, end, 0, 0, 0, null, 0, List.of(), page, size);
        }
        PunchTotals totals = jdbc.queryForObject(TOTALS, params, (rs, i) ->
                new PunchTotals(rs.getLong("punches"), rs.getLong("punching_staff")));
        if (totals == null) throw new IllegalStateException("Dashboard totals are unavailable");
        List<LocationRow> rows = jdbc.query(PAGE, params, (rs, i) -> new LocationRow(
                rs.getLong("location_id"), rs.getString("location"),
                rs.getObject("verified_from", LocalDate.class), rs.getLong("punches"),
                rs.getLong("punching_staff"), rs.getObject("devices", Long.class),
                rs.getObject("snapshot_date", LocalDate.class)));
        return new Dashboard(start, end, coverage.locations(), totals.punches(), totals.staff(),
                coverage.devices(), coverage.snapshots(), rows, page, size);
    }
}
