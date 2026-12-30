package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.dto.RfidConsolidatedRow;
import com.tamsen.rfidreport.exception.CustomMessageException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Types;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

import static com.tamsen.rfidreport.service.ReportLocationScopeService.*;

/** Separate scoped Night UI reader. The legacy report/sender and scheduler are not modified. */
@Service
public class ReportNightService {
    static final String PERMITTED = """
            SELECT m.id AS location_id, m.location, o.source_client_code, o.verified_from
            """ + VALID_OWNERSHIP + SCOPE_PREDICATE + """
              AND o.verified_from <= :nightDate
              AND (:locationId IS NULL OR m.id = :locationId)
            """;

    // Use exact authorized source identity, plus the ordinary indexed source equality.
    // A distinct location ID and binary trimmed employee/room key prevent grouping
    // different owners or case-sensitive identifiers together.
    static final String BASE = """
            WITH RECURSIVE permitted AS (
            """ + PERMITTED + """
            ), raw_events AS (
                SELECT p.location_id, p.location, e.sno,
                       BINARY TRIM(e.employee_no) AS employee_key,
                       TRIM(e.employee_no) AS employee_label,
                       COALESCE(TRIM(e.name), '') AS employee_name,
                       COALESCE(TRIM(e.designation), '') AS designation,
                       BINARY COALESCE(NULLIF(TRIM(e.room_number), ''), NULLIF(TRIM(e.location), ''), 'UNKNOWN') AS room_key,
                       COALESCE(NULLIF(TRIM(e.room_number), ''), NULLIF(TRIM(e.location), ''), 'UNKNOWN') AS room_label,
                       TIMESTAMPDIFF(SECOND, '1000-01-01 00:00:00', TIMESTAMP(e.date, e.time_from_device)) AS event_sec
                FROM permitted p JOIN main e
                    ON e.client_code = :clientCode
                   AND e.location = CONVERT(p.location USING utf8) COLLATE utf8_unicode_ci
                   AND BINARY e.client_code = BINARY p.source_client_code
                   AND BINARY e.location = BINARY p.location
                WHERE e.date BETWEEN :startDate AND :endDate
                  AND e.date >= p.verified_from
                  AND TIMESTAMP(e.date, e.time_from_device) >= :windowStart
                  AND TIMESTAMP(e.date, e.time_from_device) < :windowEnd
                  AND TIME_TO_SEC(e.time_from_device) >= 0 AND TIME_TO_SEC(e.time_from_device) < 86400
                  AND e.employee_no IS NOT NULL AND TRIM(e.employee_no) <> ''
            ), meta_ranked AS (
                SELECT r.*,
                       ROW_NUMBER() OVER (PARTITION BY location_id, employee_key
                           ORDER BY CASE WHEN employee_name = '' THEN 1 ELSE 0 END, event_sec, sno) AS name_rank,
                       ROW_NUMBER() OVER (PARTITION BY location_id, employee_key
                           ORDER BY CASE WHEN designation = '' THEN 1 ELSE 0 END, event_sec, sno) AS dept_rank
                FROM raw_events r
            ), employee_meta AS (
                SELECT location_id, employee_key, MIN(location) AS location, MIN(employee_label) AS employee_id,
                       MAX(CASE WHEN name_rank = 1 THEN employee_name END) AS employee_name,
                       MAX(CASE WHEN dept_rank = 1 THEN designation END) AS designation
                FROM meta_ranked GROUP BY location_id, employee_key
            ), configured AS (
                SELECT m.*, CAST(GREATEST(1, COALESCE((
                    SELECT d.interval_minutes FROM designation_interval_rules d
                    WHERE m.designation <> ''
                      AND LOWER(CONVERT(d.designation USING utf8mb4)) COLLATE utf8mb4_unicode_ci =
                          LOWER(CONVERT(m.designation USING utf8mb4)) COLLATE utf8mb4_unicode_ci
                      AND d.effective_date <= :nightDate
                    ORDER BY d.effective_date DESC, d.rule_id DESC LIMIT 1
                ), 30)) AS SIGNED) AS interval_minutes
                FROM employee_meta m
                WHERE (:employeeSearch = '' OR m.employee_id LIKE :employeePrefix ESCAPE '!'
                       OR m.employee_name LIKE :employeePrefix ESCAPE '!')
                  AND (:designationSearch = '' OR m.designation LIKE :designationPrefix ESCAPE '!')
                  AND (:hasExcluded = 0 OR BINARY UPPER(m.designation) NOT IN (:excluded))
            ), distinct_punches AS (
                SELECT r.location_id, r.employee_key, r.room_key, MIN(r.room_label) AS room_label,
                       r.event_sec, c.interval_minutes
                FROM raw_events r JOIN configured c ON c.location_id = r.location_id AND c.employee_key = r.employee_key
                GROUP BY r.location_id, r.employee_key, r.room_key, r.event_sec, c.interval_minutes
            ), numbered AS (
                SELECT d.*, ROW_NUMBER() OVER (PARTITION BY location_id, employee_key, room_key ORDER BY event_sec) AS rn,
                       LEAD(event_sec) OVER (PARTITION BY location_id, employee_key, room_key ORDER BY event_sec) AS next_sec,
                       COUNT(*) OVER (PARTITION BY location_id, employee_key, room_key) AS total_events
                FROM distinct_punches d
            )
            """;

    // ACTUAL: pair distinct consecutive timestamps in each room, exactly as legacy.
    static final String ACTUAL = """
            , room_stats AS (
                SELECT location_id, employee_key, room_key, MIN(room_label) AS room_label,
                       SUM(CASE WHEN MOD(rn, 2) = 1 AND next_sec - event_sec BETWEEN 1 AND 43200 THEN 1 ELSE 0 END) AS room_total,
                       1 AS complete
                FROM numbered GROUP BY location_id, employee_key, room_key
            )
            """;

    // ALL: carry both last accepted debounce timestamp and last interval window start.
    // Comparing only adjacent raw events would change legacy greedy behavior.
    // Per-room completion check refuses truncated recursive results (e.g. server recursion cap).
    static final String COLLAPSED = """
            , walk AS (
                SELECT location_id, employee_key, room_key, room_label, rn, total_events,
                       CAST(event_sec AS SIGNED) AS last_accepted,
                       CAST(event_sec AS SIGNED) AS last_window,
                       CAST(1 AS SIGNED) AS added
                FROM numbered WHERE rn = 1
                UNION ALL
                SELECT n.location_id, n.employee_key, n.room_key, n.room_label, n.rn, n.total_events,
                       CASE WHEN n.event_sec - w.last_accepted >= :debounce THEN n.event_sec ELSE w.last_accepted END,
                       CASE WHEN n.event_sec - w.last_accepted >= :debounce
                                  AND n.event_sec - w.last_window >= n.interval_minutes * 60
                            THEN n.event_sec ELSE w.last_window END,
                       CASE WHEN n.event_sec - w.last_accepted >= :debounce
                                  AND n.event_sec - w.last_window >= n.interval_minutes * 60 THEN 1 ELSE 0 END
                FROM walk w JOIN numbered n ON n.location_id = w.location_id AND n.employee_key = w.employee_key
                    AND n.room_key = w.room_key AND n.rn = w.rn + 1
            ), room_stats AS (
                SELECT location_id, employee_key, room_key, MIN(room_label) AS room_label,
                       SUM(added) AS room_total, CASE WHEN COUNT(*) = MAX(total_events) THEN 1 ELSE 0 END AS complete
                FROM walk GROUP BY location_id, employee_key, room_key
            )
            """;

    // Count and LIMIT/OFFSET at employee/location grain. Fetch room labels only
    // for the selected page; an empty page keeps a count sentinel. No Java full-list slicing.
    static final String PAGE = """
            , eligible AS (
                SELECT c.location_id, c.employee_key, c.location, c.employee_id, c.employee_name,
                       c.designation, c.interval_minutes, SUM(r.room_total) AS total_punch
                FROM configured c JOIN room_stats r ON r.location_id = c.location_id AND r.employee_key = c.employee_key
                GROUP BY c.location_id, c.employee_key, c.location, c.employee_id, c.employee_name, c.designation, c.interval_minutes
                HAVING SUM(r.room_total) >= :minPunches
            ), totals AS (SELECT COUNT(*) AS total FROM eligible),
            completeness AS (SELECT COALESCE(MIN(complete), 1) AS complete FROM room_stats),
            paged AS (
                SELECT * FROM eligible
                WHERE (:forExport = 0 OR (SELECT total FROM totals) <= :limit)
                ORDER BY total_punch, LOWER(location), LOWER(employee_name), location_id, employee_key
                LIMIT :limit OFFSET :offset
            )
            SELECT totals.total, completeness.complete, p.location_id, p.employee_id, p.location, p.employee_name,
                   p.designation, p.interval_minutes, p.total_punch, r.room_label
            FROM totals CROSS JOIN completeness
            LEFT JOIN paged p ON 1 = 1
            LEFT JOIN room_stats r ON r.location_id = p.location_id AND r.employee_key = p.employee_key
            ORDER BY p.total_punch, LOWER(p.location), LOWER(p.employee_name), p.location_id, p.employee_key, r.room_key
            """;

    public record Filter(long tenantId, Long companyId, Long branchId, Long locationId,
                         LocalDate nightDate, String employeeSearch, String designationSearch) {}
    public record Row(long locationId, String location, String employeeId, String employeeName,
                      String designation, String roomNumber, long expectedPunch, long totalPunch) {}
    public record Result(List<Row> rows, long total, int page, int size, LocalDate nightDate,
                         LocalDateTime windowStart, LocalDateTime windowEnd, String timeZone, String punchBasis) {}

    private record Key(long locationId, String employeeId) {}
    private static final class Entry {
        long locationId;
        String location, employeeId, employeeName, designation;
        int interval;
        long total;
        final Set<String> rooms = new TreeSet<>();
    }

    private final NamedParameterJdbcTemplate jdbc;
    private final ReportLocationScopeService scopes;
    private final RfidNightReportService legacy;
    private final boolean all;
    private final long debounce, minPunches;
    private final int roomsPerLine;
    private final List<String> excluded;

    public ReportNightService(NamedParameterJdbcTemplate jdbc, ReportLocationScopeService scopes,
                              RfidNightReportService legacy,
                              @Value("${rfid.night.punchBasis:ACTUAL}") String punchBasis,
                              @Value("${rfid.night.debounceSeconds:30}") long debounce,
                              @Value("${rfid.night.minPunches:3}") long minPunches,
                              @Value("${rfid.night.roomsPerLine:5}") int roomsPerLine,
                              @Value("${rfid.night.excludeDesignations:}") String exclusions) {
        this.jdbc = jdbc;
        this.scopes = scopes;
        this.legacy = legacy;
        this.all = "ALL".equalsIgnoreCase(punchBasis);
        this.debounce = debounce;
        this.minPunches = minPunches;
        this.roomsPerLine = Math.max(1, roomsPerLine);
        this.excluded = Arrays.stream(exclusions.split(",")).map(String::trim)
                .filter(v -> !v.isBlank()).map(v -> v.toUpperCase(Locale.ROOT)).distinct().toList();
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ, timeout = 90)
    public Result list(Filter f, int page, int size) {
        validatePage(page, size);
        return query(f, page, size, false);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ, timeout = 90)
    public Result exportRows(Filter f) {
        return query(f, 0, ReportTabularExportService.MAX_ROWS, true);
    }

    static long expected(String designation, int interval, long windowMinutes) {
        String dept = designation.toLowerCase(Locale.ROOT);
        boolean special = dept.contains("regional manager") || dept.contains("executive") || dept.contains("system administrator");
        int effective = special ? Math.max(interval, 60) : Math.max(1, interval);
        return (long) Math.ceil(Math.max(1, windowMinutes) / (double) effective);
    }

    private Result query(Filter f, int page, int size, boolean export) {
        validateBusinessDate(f.nightDate());
        if (f.locationId() != null && f.locationId() <= 0) throw invalid("Select a valid authorized location.");
        String employee = f.employeeSearch() == null ? "" : f.employeeSearch().trim();
        String designation = f.designationSearch() == null ? "" : f.designationSearch().trim();
        if (employee.length() > 100 || designation.length() > 100) throw invalid("Search must be at most 100 characters.");
        Scope scope = scopes.resolve(f.tenantId(), f.companyId(), f.branchId(), "view");
        scopes.requireSchema();
        LocalDateTime[] w = legacy.window(f.nightDate());
        long minutes = Math.max(1, Duration.between(w[0], w[1]).toMinutes());
        MapSqlParameterSource p = scope.params().addValue("nightDate", f.nightDate())
                .addValue("locationId", f.locationId(), Types.BIGINT)
                .addValue("startDate", w[0].toLocalDate()).addValue("endDate", w[1].toLocalDate())
                .addValue("windowStart", w[0]).addValue("windowEnd", w[1])
                .addValue("employeeSearch", employee).addValue("employeePrefix", ReportDesignationRoomService.prefix(employee))
                .addValue("designationSearch", designation).addValue("designationPrefix", ReportDesignationRoomService.prefix(designation))
                .addValue("hasExcluded", excluded.isEmpty() ? 0 : 1)
                .addValue("excluded", excluded.isEmpty() ? List.of("") : excluded)
                .addValue("debounce", debounce).addValue("minPunches", minPunches)
                .addValue("forExport", export ? 1 : 0).addValue("limit", size).addValue("offset", (long) page * size);
        if (f.locationId() != null) {
            Long allowed = jdbc.queryForObject("SELECT COUNT(*) FROM (" + PERMITTED + ") p", p, Long.class);
            if (allowed == null || allowed != 1) throw denied("Location is not permitted for this night.");
        }
        return jdbc.query(BASE + (all ? COLLAPSED : ACTUAL) + PAGE, p, rs -> {
            long total = -1;
            Map<Key, Entry> entries = new LinkedHashMap<>();
            while (rs.next()) {
                total = rs.getLong("total");
                if (rs.getInt("complete") != 1)
                    throw new CustomMessageException(HttpStatus.SERVICE_UNAVAILABLE, "REPORT-NIGHT-503",
                            "Night calculation exceeded the database recursion limit. Narrow the filters or contact your administrator.");
                if (export && total > ReportTabularExportService.MAX_ROWS)
                    throw new CustomMessageException(HttpStatus.PAYLOAD_TOO_LARGE, "REPORT-EXPORT-413",
                            "Narrow filters to at most " + ReportTabularExportService.MAX_ROWS + " matching rows.");
                long locationId = rs.getLong("location_id");
                if (rs.wasNull()) continue;
                String employeeId = rs.getString("employee_id");
                Key key = new Key(locationId, employeeId);
                Entry entry = entries.get(key);
                if (entry == null) {
                    entry = new Entry();
                    entry.locationId = locationId;
                    entry.location = rs.getString("location");
                    entry.employeeId = employeeId;
                    entry.employeeName = rs.getString("employee_name");
                    entry.designation = rs.getString("designation");
                    entry.interval = rs.getInt("interval_minutes");
                    entry.total = rs.getLong("total_punch");
                    entries.put(key, entry);
                }
                String room = rs.getString("room_label");
                if (room != null) entry.rooms.add(room);
            }
            if (total < 0) throw new IllegalStateException("Night report count unavailable.");
            List<Row> rows = entries.values().stream().map(e -> new Row(e.locationId, e.location, e.employeeId,
                    e.employeeName, e.designation, RfidConsolidatedRow.formatRooms(e.rooms, roomsPerLine),
                    expected(e.designation, e.interval, minutes), e.total)).toList();
            return new Result(rows, total, page, size, f.nightDate(), w[0], w[1], BUSINESS_ZONE.getId(), all ? "ALL" : "ACTUAL");
        });
    }
}
