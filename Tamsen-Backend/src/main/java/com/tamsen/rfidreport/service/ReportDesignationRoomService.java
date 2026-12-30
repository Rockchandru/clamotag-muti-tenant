package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.dto.DesignationRoomSummary;
import com.tamsen.rfidreport.exception.CustomMessageException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Types;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;

import static com.tamsen.rfidreport.service.ReportLocationScopeService.*;

/** Report-only Designation Room reader: existing calculation, verified ownership and DB paging. */
@Service
public class ReportDesignationRoomService {
    static final String PERMITTED = """
            SELECT m.id AS location_id, m.location, o.source_client_code, o.verified_from
            """ + VALID_OWNERSHIP + SCOPE_PREDICATE + """
              AND o.verified_from <= :fromDate
              AND (:locationId IS NULL OR m.id = :locationId)
            """;

    // Same designation/employee/name/room/tower/location visit grain as the legacy
    // repository, but verified source identity is required on every raw event.
    static final String GROUPED = """
            WITH permitted AS (
            """ + PERMITTED + """
            ), grouped AS (
                SELECT p.location_id, MIN(p.location) AS location,
                       e.designation AS designation,
                       e.employee_no AS employee_id,
                       e.name AS employee_name,
                       MIN(COALESCE(NULLIF(TRIM(e.room_number), ''), NULLIF(TRIM(e.location), ''))) AS room_number,
                       MIN(TRIM(UPPER(e.tower))) AS tower,
                       COUNT(*) AS punch_count,
                       MIN(e.time_from_device) AS first_punch,
                       MAX(e.time_from_device) AS last_punch
                FROM permitted p
                JOIN main e ON e.client_code = :clientCode
                           AND BINARY e.client_code = BINARY p.source_client_code
                           AND BINARY e.location = BINARY p.location
                WHERE e.date >= p.verified_from
                  AND e.date BETWEEN :fromDate AND :toDate
                  AND (:employeeSearch = '' OR e.employee_no LIKE :employeePrefix ESCAPE '!'
                       OR TRIM(e.name) LIKE :employeePrefix ESCAPE '!')
                  AND (:designationSearch = '' OR TRIM(e.designation) LIKE :designationPrefix ESCAPE '!')
                  AND (:towerId IS NULL OR EXISTS (
                       SELECT 1 FROM client_location_tower_master t
                       WHERE t.id = :towerId
                         AND BINARY t.client_code = BINARY p.source_client_code
                         AND BINARY t.location = BINARY p.location
                         AND BINARY t.tower = BINARY e.tower
                  ))
                GROUP BY p.location_id, e.designation, e.employee_no, e.name,
                         COALESCE(NULLIF(TRIM(e.room_number), ''), NULLIF(TRIM(e.location), '')),
                         TRIM(UPPER(e.tower))
            )
            """;
    static final String COUNT_SQL = GROUPED + " SELECT COUNT(*) FROM grouped ";
    static final String PAGE_SQL = GROUPED + """
            SELECT designation, employee_id, employee_name, room_number, tower, location,
                   punch_count, first_punch, last_punch
            FROM grouped
            ORDER BY designation, employee_id, room_number, location_id, tower, employee_name
            LIMIT :limit OFFSET :offset
            """;

    public record Filter(long tenantId, Long companyId, Long branchId, Long locationId, Long towerId,
                         LocalDate fromDate, LocalDate toDate, String employeeSearch, String designationSearch) {}
    public record Result(List<DesignationRoomSummary> rows, long total, int page, int size,
                         LocalDate fromDate, LocalDate toDate, String timeZone) {}

    private final NamedParameterJdbcTemplate jdbc;
    private final ReportLocationScopeService scopes;
    private final SummaryService summary;

    public ReportDesignationRoomService(NamedParameterJdbcTemplate jdbc,
                                        ReportLocationScopeService scopes, SummaryService summary) {
        this.jdbc = jdbc;
        this.scopes = scopes;
        this.summary = summary;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Result list(Filter filter, int page, int size) {
        validatePage(page, size);
        return query(filter, page, size, false);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Result exportRows(Filter filter) {
        return query(filter, 0, ReportTabularExportService.MAX_ROWS, true);
    }

    static String prefix(String value) {
        return value.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
    }

    private Result query(Filter f, int page, int size, boolean export) {
        validateBusinessDate(f.fromDate());
        validateBusinessDate(f.toDate());
        if (f.toDate().isBefore(f.fromDate()) || ChronoUnit.DAYS.between(f.fromDate(), f.toDate()) > 30)
            throw invalid("Choose at most 31 inclusive report days.");
        if ((f.locationId() != null && f.locationId() <= 0)
                || (f.towerId() != null && (f.towerId() <= 0 || f.locationId() == null)))
            throw invalid("Select a specific authorized location before choosing a tower.");
        String employee = f.employeeSearch() == null ? "" : f.employeeSearch().trim();
        String designation = f.designationSearch() == null ? "" : f.designationSearch().trim();
        if (employee.length() > 100 || designation.length() > 100) throw invalid("Search must be at most 100 characters.");
        Scope scope = scopes.resolve(f.tenantId(), f.companyId(), f.branchId(), "view");
        scopes.requireSchema();
        MapSqlParameterSource p = scope.params()
                .addValue("locationId", f.locationId(), Types.BIGINT)
                .addValue("towerId", f.towerId(), Types.BIGINT)
                .addValue("fromDate", f.fromDate()).addValue("toDate", f.toDate())
                .addValue("employeeSearch", employee).addValue("employeePrefix", prefix(employee))
                .addValue("designationSearch", designation).addValue("designationPrefix", prefix(designation))
                .addValue("limit", size).addValue("offset", (long) page * size);
        if (f.locationId() != null) {
            Long allowed = jdbc.queryForObject("SELECT COUNT(*) FROM (" + PERMITTED + ") p", p, Long.class);
            if (allowed == null || allowed != 1) throw denied("Location is not permitted for this period.");
        }
        if (f.towerId() != null) {
            Long allowed = jdbc.queryForObject("""
                    SELECT COUNT(*) FROM (
                    """ + PERMITTED + """
                    ) p JOIN client_location_tower_master t ON BINARY t.client_code = BINARY p.source_client_code
                         AND BINARY t.location = BINARY p.location
                    WHERE t.id = :towerId
                    """, p, Long.class);
            if (allowed == null || allowed != 1) throw denied("Tower is not in the permitted location.");
        }
        Long count = jdbc.queryForObject(COUNT_SQL, p, Long.class);
        if (count == null) throw new IllegalStateException("Designation room count unavailable.");
        if (export && count > ReportTabularExportService.MAX_ROWS)
            throw new CustomMessageException(HttpStatus.PAYLOAD_TOO_LARGE, "REPORT-EXPORT-413",
                    "Narrow filters to at most " + ReportTabularExportService.MAX_ROWS + " matching rows.");
        List<Object[]> raw = count <= (long)page * size ? List.of() : jdbc.query(PAGE_SQL, p,
                (rs, i) -> new Object[]{rs.getString("designation"), rs.getString("employee_id"),
                        rs.getString("employee_name"), rs.getString("room_number"), rs.getString("tower"),
                        rs.getString("location"), rs.getLong("punch_count"), rs.getString("first_punch"),
                        rs.getString("last_punch")});
        // Preserve the existing designation interval / expected / missing / status logic.
        // Builder expects inclusive dates. Never pass a next-day exclusive end as inclusive.
        List<DesignationRoomSummary> rows = summary.buildDesignationRoomSummaries(raw, f.fromDate(), f.toDate());
        for (int i = 0; i < rows.size(); i++) rows.get(i).setsNo(page * size + i + 1);
        return new Result(rows, count, page, size, f.fromDate(), f.toDate(), BUSINESS_ZONE.getId());
    }
}
