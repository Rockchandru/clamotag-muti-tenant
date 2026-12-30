package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.config.RfidReportScope;
import com.tamsen.rfidreport.config.TenantContext;
import com.tamsen.rfidreport.dto.PagedResponse;
import com.tamsen.rfidreport.dto.RoleComplianceDTO;
import com.tamsen.rfidreport.dto.StaffPerformanceDTO;
import com.tamsen.rfidreport.exception.CustomMessageException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;

/**
 * Master Admin's all-tenant dashboard reads only precomputed daily data.
 * Never delegate a null/MASTER client to the legacy raw swipe service.
 * Tenant + employee number is the current rollup identity, not employee number alone.
 */
@Service
public class MasterDashboardPerformanceService {
    static final int MAX_WINDOW_DAYS = 93;
    static final int MAX_PAGE_SIZE = 100;

    // Keep the existing per-employee rollup calculation, scoring and designation normalization.
    // Bound the query by the active tenant list and requested business dates.
    static final String BASE = """
            WITH pre AS (
                SELECT pd.client_code, pd.employee_no, pd.name, pd.designation, pd.location,
                       pd.actual_punch, CASE WHEN pd.present_flag THEN 1 ELSE 0 END AS present_mark,
                       pd.expected_punch, pd.interval_minutes,
                       ROW_NUMBER() OVER (PARTITION BY pd.client_code, pd.employee_no
                                          ORDER BY pd.performance_date ASC, pd.id ASC) AS rn
                FROM performance_daily pd
                WHERE pd.client_code IN (:clients)
                  AND pd.performance_date BETWEEN :fromDate AND :toDate
                  AND (:location IS NULL OR UPPER(TRIM(pd.location)) = :location)
            ), emp AS (
                SELECT client_code, employee_no, MAX(CASE WHEN rn = 1 THEN name END) AS name,
                       MAX(CASE WHEN rn = 1 THEN designation END) AS designation,
                       MAX(CASE WHEN rn = 1 THEN location END) AS location,
                       SUM(actual_punch) AS actual_punch, SUM(present_mark) AS present_days,
                       MAX(expected_punch) AS per_day_expected, MAX(interval_minutes) AS interval_minutes
                FROM pre GROUP BY client_code, employee_no
            ), scored AS (
                SELECT e.*,
                       CASE WHEN e.per_day_expected > 0
                            THEN ROUND(LEAST(100.0, e.actual_punch * 100.0 /
                                             (e.per_day_expected * :windowDays)), 2)
                            ELSE 0.0 END AS score,
                       CASE WHEN e.designation IS NULL OR TRIM(e.designation) = '' THEN 'UNKNOWN'
                            ELSE REPLACE(REPLACE(REPLACE(UPPER(TRIM(REPLACE(e.designation, '-', ' '))),
                                                        '  ', ' '), '  ', ' '), '  ', ' ') END AS norm_designation
                FROM emp e
            )
            """;

    static final String TOP_FILTER = " WHERE score >= 40.0 AND norm_designation NOT IN ('OUT SOURCE', 'OUTSOURCE')";
    static final String LOW_FILTER = " WHERE score < 40.0 AND norm_designation NOT IN ('OUT SOURCE', 'OUTSOURCE')";
    static final String STAFF_SUMMARY = """
            SELECT COUNT(*) AS total_employees,
                   COALESCE(SUM(CASE WHEN actual_punch > 0 THEN 1 ELSE 0 END), 0) AS active_employees,
                   COALESCE(SUM(CASE WHEN actual_punch = 0 THEN 1 ELSE 0 END), 0) AS absent_employees,
                   COALESCE(AVG(score), 0) AS avg_score,
                   COALESCE(SUM(CASE WHEN score >= 50.0 THEN 1 ELSE 0 END), 0) AS compliant
            FROM scored
            """;
    static final String ROLES = """
            , roles AS (
                SELECT norm_designation AS designation, COUNT(*) AS total_employees,
                       SUM(CASE WHEN score >= 50.0 THEN 1 ELSE 0 END) AS compliant,
                       ROUND(AVG(score), 2) AS avg_score, MAX(interval_minutes) AS interval_minutes
                FROM scored GROUP BY norm_designation
            )
            """;
    static final String ROLE_PAGE = """
            SELECT * FROM roles
            ORDER BY total_employees DESC,
                     ROUND(compliant * 100.0 / total_employees, 2) DESC, designation ASC
            LIMIT :limit OFFSET :offset
            """;
    static final String ROLE_SUMMARY = """
            SELECT COUNT(DISTINCT norm_designation) AS role_count,
                   COUNT(*) AS total_employees,
                   COALESCE(SUM(CASE WHEN score >= 50.0 THEN 1 ELSE 0 END), 0) AS compliant,
                   COALESCE(AVG(score), 0) AS avg_score
            FROM scored
            """;

    private final RfidReportScope reportScope;
    private final NamedParameterJdbcTemplate jdbc;

    public MasterDashboardPerformanceService(RfidReportScope reportScope, NamedParameterJdbcTemplate jdbc) {
        this.reportScope = reportScope;
        this.jdbc = jdbc;
    }

    public PagedResponse<StaffPerformanceDTO> staff(LocalDate from, LocalDate to, String location,
                                                    int page, int pageSize, boolean top) {
        Window window = window(from, to, location, page, pageSize);
        if (window.clients().isEmpty()) {
            return response(window, 0, new PagedResponse.OverallSummary(), List.of());
        }
        String filter = top ? TOP_FILTER : LOW_FILTER;
        String order = " ORDER BY score " + (top ? "DESC" : "ASC")
                + ", LOWER(name), name, client_code, employee_no";
        List<StaffPerformanceDTO> rows = jdbc.query(BASE + " SELECT * FROM scored" + filter + order
                        + " LIMIT :limit OFFSET :offset", window.params(),
                (rs, index) -> {
                    StaffPerformanceDTO dto = new StaffPerformanceDTO(
                            rs.getString("employee_no"), rs.getString("name"),
                            rs.getString("designation"), rs.getString("location"),
                            rs.getInt("present_days"), window.days(), rs.getLong("actual_punch"),
                            rs.getLong("per_day_expected") * window.days());
                    dto.setClientCode(rs.getString("client_code"));
                    dto.setPerformanceScore(rs.getDouble("score"));
                    dto.setRank(Math.toIntExact(window.offset() + index + 1));
                    return dto;
                });
        PagedResponse.OverallSummary summary = jdbc.queryForObject(BASE + STAFF_SUMMARY + filter,
                window.params(), (rs, row) -> staffSummary(rs));
        if (summary == null) summary = new PagedResponse.OverallSummary();
        return response(window, summary.getTotalEmployees(), summary, rows);
    }

    public PagedResponse<RoleComplianceDTO> compliance(LocalDate from, LocalDate to, String location,
                                                        int page, int pageSize) {
        Window window = window(from, to, location, page, pageSize);
        if (window.clients().isEmpty()) {
            return response(window, 0, new PagedResponse.OverallSummary(), List.of());
        }
        List<RoleComplianceDTO> rows = jdbc.query(BASE + ROLES + ROLE_PAGE, window.params(),
                (rs, index) -> new RoleComplianceDTO(rs.getString("designation"),
                        rs.getInt("total_employees"), rs.getInt("compliant"),
                        rs.getDouble("avg_score"), rs.getLong("interval_minutes")));
        RoleSummary result = jdbc.queryForObject(BASE + ROLE_SUMMARY, window.params(), (rs, index) -> {
            PagedResponse.OverallSummary summary = new PagedResponse.OverallSummary();
            applyCompliance(summary, rs.getLong("total_employees"), rs.getLong("compliant"));
            // Global average is employee-weighted, not an average of tenant/role percentages.
            summary.setAvgPerformanceScore(rs.getDouble("avg_score"));
            return new RoleSummary(rs.getLong("role_count"), summary);
        });
        if (result == null) result = new RoleSummary(0, new PagedResponse.OverallSummary());
        return response(window, result.roleCount(), result.summary(), rows);
    }

    private Window window(LocalDate from, LocalDate to, String location, int page, int pageSize) {
        if (!TenantContext.isMasterAdmin() || !TenantContext.isGlobalScope()) {
            throw new CustomMessageException(HttpStatus.FORBIDDEN, "PERFORMANCE-SCOPE-403",
                    "All-tenant performance is restricted to global Master Admin scope");
        }
        RfidReportScope.Resolved resolved = reportScope.resolve();
        if (!resolved.global()) {
            throw new CustomMessageException(HttpStatus.FORBIDDEN, "PERFORMANCE-SCOPE-403",
                    "Invalid all-tenant performance scope");
        }
        long days = ChronoUnit.DAYS.between(from, to) + 1;
        if (days < 1 || days > MAX_WINDOW_DAYS) {
            throw new IllegalArgumentException("All-tenant performance supports up to " + MAX_WINDOW_DAYS + " days");
        }
        int safePage = Math.max(page, 1);
        int safeSize = pageSize <= 0 ? 10 : Math.min(pageSize, MAX_PAGE_SIZE);
        long offset = ((long) safePage - 1) * safeSize;
        if (offset + safeSize > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Page is out of range");
        }
        String loc = location == null || location.isBlank() || "ALL".equalsIgnoreCase(location.trim())
                ? null : location.trim().toUpperCase(Locale.ROOT);
        return new Window(from, to, loc, (int) days, safePage, safeSize, offset, resolved.clientCodes());
    }

    private static PagedResponse.OverallSummary staffSummary(ResultSet rs) throws SQLException {
        PagedResponse.OverallSummary summary = new PagedResponse.OverallSummary();
        applyCompliance(summary, rs.getLong("total_employees"), rs.getLong("compliant"));
        summary.setActiveEmployees(rs.getLong("active_employees"));
        summary.setAbsentEmployees(rs.getLong("absent_employees"));
        summary.setAvgPerformanceScore(rs.getDouble("avg_score"));
        return summary;
    }

    private static void applyCompliance(PagedResponse.OverallSummary summary, long total, long compliant) {
        summary.setTotalEmployees(total);
        summary.setTotalCompliant(compliant);
        summary.setTotalNonCompliant(total - compliant);
        summary.setOverallCompliancePercent(total == 0 ? 0.0 : compliant * 100.0 / total);
    }

    private static <T> PagedResponse<T> response(Window window, long total,
                                                PagedResponse.OverallSummary summary, List<T> rows) {
        return new PagedResponse<>(window.from().toString(), window.to().toString(),
                window.location() == null ? "ALL" : window.location(), window.page(), window.size(),
                total, summary, rows);
    }

    private record RoleSummary(long roleCount, PagedResponse.OverallSummary summary) {}

    private record Window(LocalDate from, LocalDate to, String location, int days,
                          int page, int size, long offset, List<String> clients) {
        MapSqlParameterSource params() {
            return new MapSqlParameterSource()
                    .addValue("fromDate", java.sql.Date.valueOf(from))
                    .addValue("toDate", java.sql.Date.valueOf(to))
                    .addValue("location", location, java.sql.Types.VARCHAR)
                    .addValue("windowDays", days)
                    .addValue("limit", size)
                    .addValue("offset", offset)
                    .addValue("clients", clients);
        }
    }
}
