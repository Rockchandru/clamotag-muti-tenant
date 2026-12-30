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
import java.nio.charset.StandardCharsets;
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

    // Single raw scan, with metadata selected by window functions before search.
    // Stable binary employee/room keys preserve distinct identities.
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
            ), tagged AS (
                SELECT location_id, location, employee_key, employee_label, room_key, room_label, event_sec,
                       FIRST_VALUE(employee_name) OVER (PARTITION BY location_id, employee_key
                           ORDER BY CASE WHEN employee_name = '' THEN 1 ELSE 0 END, event_sec, sno) AS employee_name,
                       FIRST_VALUE(designation) OVER (PARTITION BY location_id, employee_key
                           ORDER BY CASE WHEN designation = '' THEN 1 ELSE 0 END, event_sec, sno) AS designation
                FROM raw_events
            ), filtered AS (
                SELECT DISTINCT location_id, location, employee_key, employee_label, room_key, room_label,
                       event_sec, employee_name, designation
                FROM tagged m
                WHERE (:employeeSearch = '' OR m.employee_label LIKE :employeePrefix ESCAPE '!'
                       OR m.employee_name LIKE :employeePrefix ESCAPE '!')
                  AND (:designationSearch = '' OR m.designation LIKE :designationPrefix ESCAPE '!')
                  AND (:hasExcluded = 0 OR BINARY UPPER(m.designation) NOT IN (:excluded))
            )
            """;

    static final String RULE_INTERVAL = """
            CAST(GREATEST(1, COALESCE((
                SELECT d.interval_minutes FROM designation_interval_rules d
                WHERE m.designation <> ''
                  AND LOWER(CONVERT(d.designation USING utf8mb4)) COLLATE utf8mb4_unicode_ci =
                      LOWER(CONVERT(m.designation USING utf8mb4)) COLLATE utf8mb4_unicode_ci
                  AND d.effective_date <= :nightDate
                ORDER BY d.effective_date DESC, d.rule_id DESC LIMIT 1
            ), 30)) AS SIGNED)
            """;

    // For windows at most 12 hours, every distinct ordered consecutive pair
    // necessarily meets the old 12-hour gap rule. Count pairs directly without
    // a per-room ROW_NUMBER/LEAD sort. Longer custom windows keep exact pairing.
    static final String SHORT_ACTUAL = """
            , room_stats AS (
                SELECT location_id, employee_key, room_key, MIN(room_label) AS room_label,
                       MIN(location) AS location, MIN(employee_label) AS employee_id,
                       MIN(employee_name) AS employee_name, MIN(designation) AS designation,
                       FLOOR(COUNT(*) / 2) AS room_total, 1 AS complete
                FROM filtered GROUP BY location_id, employee_key, room_key
            )
            """;

    static final String ACTUAL = """
            , numbered AS (
                SELECT m.*, ROW_NUMBER() OVER (PARTITION BY location_id, employee_key, room_key ORDER BY event_sec) AS rn,
                       LEAD(event_sec) OVER (PARTITION BY location_id, employee_key, room_key ORDER BY event_sec) AS next_sec
                FROM filtered m
            ), room_stats AS (
                SELECT location_id, employee_key, room_key, MIN(room_label) AS room_label,
                       MIN(location) AS location, MIN(employee_label) AS employee_id,
                       MIN(employee_name) AS employee_name, MIN(designation) AS designation,
                       SUM(CASE WHEN MOD(rn, 2) = 1 AND next_sec - event_sec BETWEEN 1 AND 43200 THEN 1 ELSE 0 END) AS room_total,
                       1 AS complete
                FROM numbered GROUP BY location_id, employee_key, room_key
            )
            """;

    // ALL: preserve BOTH greedy timestamp state variables, rather than substituting
    // adjacent-event gaps. Incomplete recursive walks fail closed.
    static final String COLLAPSED = """
            , configured_events AS (
                SELECT m.*,
            """ + RULE_INTERVAL + """
                AS interval_minutes FROM filtered m
            ), numbered AS (
                SELECT d.*, ROW_NUMBER() OVER (PARTITION BY location_id, employee_key, room_key ORDER BY event_sec) AS rn,
                       COUNT(*) OVER (PARTITION BY location_id, employee_key, room_key) AS total_events
                FROM configured_events d
            ), walk AS (
                SELECT location_id, employee_key, room_key, room_label, location, employee_label, employee_name, designation,
                       rn, total_events,
                       CAST(event_sec AS SIGNED) AS last_accepted,
                       CAST(event_sec AS SIGNED) AS last_window,
                       CAST(1 AS SIGNED) AS added
                FROM numbered WHERE rn = 1
                UNION ALL
                SELECT n.location_id, n.employee_key, n.room_key, n.room_label, n.location, n.employee_label, n.employee_name, n.designation,
                       n.rn, n.total_events,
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
                       MIN(location) AS location, MIN(employee_label) AS employee_id,
                       MIN(employee_name) AS employee_name, MIN(designation) AS designation,
                       SUM(added) AS room_total, CASE WHEN COUNT(*) = MAX(total_events) THEN 1 ELSE 0 END AS complete
                FROM walk GROUP BY location_id, employee_key, room_key
            )
            """;

    // One aggregate chain; do not re-reference raw/room CTEs for count,
    // completeness, page and room labels (MariaDB can re-evaluate them).
    // Each row carries a hex-encoded room list and the expected ASCII length.
    // Never silently accept GROUP_CONCAT truncation or delimiters in room names.
    static final String PAGE = """
            , employee_rollup AS (
                SELECT location_id, employee_key, MIN(location) AS location, MIN(employee_id) AS employee_id,
                       MIN(employee_name) AS employee_name, MIN(designation) AS designation,
                       SUM(room_total) AS total_punch, MIN(complete) AS complete,
                       GROUP_CONCAT(HEX(room_label) ORDER BY room_key SEPARATOR ',') AS room_hex,
                       SUM(CHAR_LENGTH(HEX(room_label))) + COUNT(*) - 1 AS room_hex_length
                FROM room_stats GROUP BY location_id, employee_key
            ), ranked AS (
                SELECT e.*,
                       SUM(CASE WHEN total_punch >= :minPunches THEN 1 ELSE 0 END) OVER () AS total,
                       MIN(complete) OVER () AS complete_all,
                       ROW_NUMBER() OVER (ORDER BY CASE WHEN total_punch >= :minPunches THEN 0 ELSE 1 END,
                           total_punch, LOWER(location), LOWER(employee_name), location_id, employee_key) AS row_no
                FROM employee_rollup e
            )
            SELECT m.total, m.complete_all AS complete, m.row_no, m.location_id, m.employee_id,
                   m.location, m.employee_name, m.designation, m.total_punch, m.room_hex, m.room_hex_length,
            """ + RULE_INTERVAL + """
                AS interval_minutes
            FROM ranked m
            WHERE row_no = 1 OR (total_punch >= :minPunches AND row_no > :offset AND row_no <= :offset + :limit
                   AND (:forExport = 0 OR total <= :limit))
            ORDER BY row_no
            """;

    public record Filter(long tenantId, Long companyId, Long branchId, Long locationId,
                         LocalDate nightDate, String employeeSearch, String designationSearch) {}
    public record Row(long locationId, String location, String employeeId, String employeeName,
                      String designation, String roomNumber, long expectedPunch, long totalPunch) {}
    public record Result(List<Row> rows, long total, int page, int size, LocalDate nightDate,
                         LocalDateTime windowStart, LocalDateTime windowEnd, String timeZone, String punchBasis) {}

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
        String calculation = all ? COLLAPSED
                : Duration.between(w[0], w[1]).compareTo(Duration.ofHours(12)) <= 0 ? SHORT_ACTUAL : ACTUAL;
        return jdbc.query(BASE + calculation + PAGE, p, rs -> {
            long total = 0;
            List<Row> rows = new ArrayList<>();
            while (rs.next()) {
                total = rs.getLong("total");
                if (rs.getInt("complete") != 1)
                    throw new CustomMessageException(HttpStatus.SERVICE_UNAVAILABLE, "REPORT-NIGHT-503",
                            "Night calculation exceeded the database recursion limit. Narrow the filters or contact your administrator.");
                if (export && total > ReportTabularExportService.MAX_ROWS)
                    throw new CustomMessageException(HttpStatus.PAYLOAD_TOO_LARGE, "REPORT-EXPORT-413",
                            "Narrow filters to at most " + ReportTabularExportService.MAX_ROWS + " matching rows.");
                long rowNo = rs.getLong("row_no");
                // The first ranked row is also a count/completeness sentinel.
                if (rowNo <= (long) page * size || rowNo > (long) page * size + size || rowNo > total) continue;
                String dept = rs.getString("designation");
                rows.add(new Row(rs.getLong("location_id"), rs.getString("location"),
                        rs.getString("employee_id"), rs.getString("employee_name"), dept,
                        decodeRooms(rs.getString("room_hex"), rs.getLong("room_hex_length"), roomsPerLine),
                        expected(dept, rs.getInt("interval_minutes"), minutes), rs.getLong("total_punch")));
            }
            return new Result(rows, total, page, size, f.nightDate(), w[0], w[1], BUSINESS_ZONE.getId(), all ? "ALL" : "ACTUAL");
        });
    }

    static String decodeRooms(String encoded, long expectedLength, int perLine) {
        if (encoded == null || encoded.length() != expectedLength)
            throw new CustomMessageException(HttpStatus.SERVICE_UNAVAILABLE, "REPORT-NIGHT-503",
                    "Night room list exceeded the database aggregation limit. Narrow filters or contact your administrator.");
        Set<String> rooms = new TreeSet<>();
        try {
            for (String value : encoded.split(",", -1))
                rooms.add(new String(HexFormat.of().parseHex(value), StandardCharsets.UTF_8));
        } catch (IllegalArgumentException ex) {
            throw new CustomMessageException(HttpStatus.SERVICE_UNAVAILABLE, "REPORT-NIGHT-503",
                    "Night room list is unavailable.");
        }
        return RfidConsolidatedRow.formatRooms(rooms, perLine);
    }
}
