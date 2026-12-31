package com.tamsen.rfidreport.service;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

import static com.tamsen.rfidreport.service.ReportLocationScopeService.*;

/**
 * Read-only Offline Room report. Historical ownership applies to every event;
 * the legacy receipt-time definition is retained, not device-heartbeat status.
 * Does not use the legacy rollup or the mail repository.
 */
@Service
public class ReportOfflineRoomService {
    static final String PERMITTED = """
            SELECT m.id AS location_id, m.location, o.source_client_code, o.verified_from
            """ + VALID_OWNERSHIP + SCOPE_PREDICATE + """
              AND o.verified_from <= :toDate
              AND (:locationId IS NULL OR m.id = :locationId)
            """;

    static final String ROOMS = """
            WITH permitted AS (
            """ + PERMITTED + """
            ), rooms AS (
                SELECT p.location_id,
                       MIN(p.location) AS location,
                       MIN(COALESCE(e.tower, '')) AS tower,
                       MIN(e.room_number) AS room_number,
                       MAX(CASE WHEN e.time_of_sheet_update >= :start
                                THEN 1 ELSE 0 END) AS reported,
                       MAX(CASE WHEN e.time_of_sheet_update < :start
                                 AND TIME_TO_SEC(e.time_from_device) BETWEEN 0 AND 86399
                                 AND TIMESTAMP(e.date, e.time_from_device) < :start
                                THEN TIMESTAMP(e.date, e.time_from_device)
                                ELSE NULL END) AS last_punch
                FROM permitted p
                JOIN main e ON e.client_code = CONVERT(:clientCode USING utf8) COLLATE utf8_unicode_ci
                           AND BINARY e.client_code = BINARY p.source_client_code
                           AND e.location = CONVERT(p.location USING utf8) COLLATE utf8_unicode_ci
                           AND BINARY e.location = BINARY p.location
                WHERE e.date >= p.verified_from AND e.date <= :toDate
                  AND e.time_of_sheet_update < :end
                  AND e.room_number IS NOT NULL AND TRIM(e.room_number) <> ''
                  AND (:roomSearch = '' OR LOCATE(:roomSearch, e.room_number) > 0)
                  AND (:towerId IS NULL OR EXISTS (
                       SELECT 1 FROM client_location_tower_master t
                       WHERE t.id = :towerId
                         AND BINARY t.client_code = BINARY p.source_client_code
                         AND BINARY t.location = BINARY p.location
                         AND BINARY t.tower = BINARY e.tower
                  ))
                GROUP BY p.location_id, BINARY COALESCE(e.tower, ''), BINARY e.room_number
            )
            """;

    static final String COUNT_SQL = ROOMS + """
            SELECT COUNT(*) AS total_rooms,
                   COALESCE(SUM(reported), 0) AS reported_rooms,
                   COALESCE(SUM(CASE WHEN reported = 0 THEN 1 ELSE 0 END), 0) AS offline_rooms
            FROM rooms
            """;

    static final String PAGE_SQL = ROOMS + """
            SELECT location_id, location, tower, room_number, last_punch
            FROM rooms WHERE reported = 0
            ORDER BY location, location_id, BINARY tower, BINARY room_number
            LIMIT :limit OFFSET :offset
            """;

    // The indexed non-binary location equality above is a coarse candidate
    // predicate only. The exact BINARY comparison remains the authorization
    // boundary. Current main.location is utf8/utf8_unicode_ci (schema audit).
    // One aggregation feeds both counts and the page; row 1 acts as a summary
    // sentinel even when the requested page is empty or all rooms are reported.
    static final String COUNTED_PAGE_SQL = ROOMS + """
            , ranked AS (
                SELECT location_id, location, tower, room_number, last_punch, reported,
                       COUNT(*) OVER () AS total_rooms,
                       SUM(reported) OVER () AS reported_rooms,
                       COUNT(*) OVER () - SUM(reported) OVER () AS offline_rooms,
                       ROW_NUMBER() OVER (ORDER BY reported, location, location_id,
                                                    BINARY tower, BINARY room_number) AS row_no
                FROM rooms
            )
            SELECT location_id, location, tower, room_number, last_punch, reported,
                   total_rooms, reported_rooms, offline_rooms, row_no
            FROM ranked
            WHERE row_no = 1 OR (reported = 0 AND row_no > :offset AND row_no <= :offset + :limit)
            ORDER BY row_no
            """;

    // The benchmarked composite path is only for one already authorized source.
    // Check the existing full-column, ordered key in the actual datasource; no
    // dependency on an index migration or FORCE INDEX on a missing key.
    static final String LOCATION_INDEX_CHECK = """
            SHOW INDEX FROM main
            WHERE Key_name = 'idx_main_client_loc_date' AND Sub_part IS NULL
              AND ((Seq_in_index = 1 AND Column_name = 'client_code')
                OR (Seq_in_index = 2 AND Column_name = 'location')
                OR (Seq_in_index = 3 AND Column_name = 'date'))
            """;

    static String selectedIndexSql(String base) {
        return base.replace("JOIN main e ON", "JOIN main e FORCE INDEX (idx_main_client_loc_date) ON")
                .replace("WHERE e.date >= p.verified_from AND e.date <= :toDate",
                        """
                        WHERE e.date >= p.verified_from AND e.date <= :toDate
                          AND (:locationId IS NULL OR (
                               e.location = CONVERT(:sourceLocation USING utf8) COLLATE utf8_unicode_ci
                               AND e.date >= :historyFrom))
                        """);
    }

    public record Room(long locationId, String location, String tower, String roomNumber,
                       LocalDateTime lastPunch) {}
    public record Counts(long totalRooms, long reportedRooms, long offlineCount) {}
    public record Result(List<Room> rows, long total, int page, int size, Counts summary,
                         LocalDate fromDate, LocalDate toDate, String timeZone) {}

    record VerifiedLocation(String sourceLocation, LocalDate verifiedFrom) {}
    record CountedRoom(Room room, Counts counts, long rowNumber, boolean reported) {}

    private final NamedParameterJdbcTemplate jdbc;
    private final ReportLocationScopeService scopes;

    public ReportOfflineRoomService(NamedParameterJdbcTemplate jdbc, ReportLocationScopeService scopes) {
        this.jdbc = jdbc;
        this.scopes = scopes;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ, timeout = 90)
    public Result list(long tenantId, Long companyId, Long branchId, Long locationId, Long towerId,
                       LocalDate fromDate, LocalDate toDate, String roomSearch, int page, int size) {
        validatePage(page, size);
        return query(tenantId, companyId, branchId, locationId, towerId,
                fromDate, toDate, roomSearch, page, size, false);
    }

    // Export uses the exact list boundary and SQL, in one consistent read snapshot.
    // A large result is rejected explicitly, never silently truncated.
    public static final int MAX_EXPORT_ROWS = ReportTabularExportService.MAX_ROWS;

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Result exportRows(long tenantId, Long companyId, Long branchId, Long locationId, Long towerId,
                             LocalDate fromDate, LocalDate toDate, String roomSearch) {
        return query(tenantId, companyId, branchId, locationId, towerId,
                fromDate, toDate, roomSearch, 0, MAX_EXPORT_ROWS, true);
    }

    private Result query(long tenantId, Long companyId, Long branchId, Long locationId, Long towerId,
                         LocalDate fromDate, LocalDate toDate, String roomSearch, int page, int size,
                         boolean export) {
        validateBusinessDate(fromDate);
        validateBusinessDate(toDate);
        if (toDate.isBefore(fromDate) || ChronoUnit.DAYS.between(fromDate, toDate) > 30) {
            throw invalid("Choose a report period of at most 31 inclusive days.");
        }
        if ((locationId != null && locationId <= 0)
                || (towerId != null && (towerId <= 0 || locationId == null))) {
            throw invalid("A specific authorized location is required for a specific tower.");
        }
        String search = roomSearch == null ? "" : roomSearch.trim();
        if (search.length() > 100) throw invalid("Room search must be at most 100 characters.");
        Scope scope = scopes.resolve(tenantId, companyId, branchId, "view");
        scopes.requireSchema();
        MapSqlParameterSource params = scope.params()
                .addValue("limit", size)
                .addValue("offset", (long) page * size)
                .addValue("locationId", locationId, Types.BIGINT)
                .addValue("towerId", towerId, Types.BIGINT)
                .addValue("fromDate", fromDate)
                .addValue("toDate", toDate)
                .addValue("roomSearch", search)
                .addValue("start", Timestamp.valueOf(fromDate.atStartOfDay()))
                .addValue("end", Timestamp.valueOf(toDate.plusDays(1).atStartOfDay()));

        // Reject an explicitly selected ID outside the verified scope; never fall back to All.
        // Bind the already authorized location and full verified history start as constants.
        // These redundant coarse predicates allow the optimizer to consider the existing
        // (client_code, location, date) index; the exact ownership join remains mandatory.
        params.addValue("sourceLocation", null, Types.VARCHAR)
                .addValue("historyFrom", null, Types.DATE);
        if (locationId != null) {
            List<VerifiedLocation> selected = jdbc.query(
                    "SELECT p.location, p.verified_from FROM (" + PERMITTED + ") p", params,
                    (rs, i) -> new VerifiedLocation(rs.getString("location"),
                            rs.getDate("verified_from").toLocalDate()));
            if (selected.size() != 1) throw denied("Location is not permitted for this period.");
            params.addValue("sourceLocation", selected.get(0).sourceLocation(), Types.VARCHAR)
                    .addValue("historyFrom", selected.get(0).verifiedFrom(), Types.DATE);
        }
        if (towerId != null) {
            Long count = jdbc.queryForObject("""
                    SELECT COUNT(*) FROM (
                    """ + PERMITTED + """
                    ) p JOIN client_location_tower_master t
                       ON BINARY t.client_code = BINARY p.source_client_code
                       AND BINARY t.location = BINARY p.location
                    WHERE t.id = :towerId
                    """, params, Long.class);
            if (count == null || count != 1) throw denied("Tower is not in the permitted location.");
        }

        // All locations, missing/mismatched key: use the original optimizer path.
        // Selected location with verified existing key: match benchmark variant C.
        boolean composite = locationId != null && jdbc.query(LOCATION_INDEX_CHECK, params,
                (rs, i) -> rs.getInt("Seq_in_index")).size() == 3;
        String countSql = composite ? selectedIndexSql(COUNT_SQL) : COUNT_SQL;
        String pageSql = composite ? selectedIndexSql(PAGE_SQL) : PAGE_SQL;
        String countedSql = composite ? selectedIndexSql(COUNTED_PAGE_SQL) : COUNTED_PAGE_SQL;
        if (!export) {
            List<CountedRoom> pageRows = jdbc.query(countedSql, params, (rs, i) ->
                    new CountedRoom(readRoom(rs), new Counts(rs.getLong("total_rooms"),
                            rs.getLong("reported_rooms"), rs.getLong("offline_rooms")),
                            rs.getLong("row_no"), rs.getBoolean("reported")));
            Counts counts = pageRows.isEmpty() ? new Counts(0, 0, 0) : pageRows.get(0).counts();
            long offset = (long) page * size;
            // Never return the summary sentinel as a data row on later/empty pages.
            List<Room> rows = pageRows.stream()
                    .filter(r -> !r.reported() && r.rowNumber() > offset && r.rowNumber() <= offset + size)
                    .map(CountedRoom::room).toList();
            return new Result(rows, counts.offlineCount(), page, size, counts, fromDate, toDate, BUSINESS_ZONE.getId());
        }

        Counts counts = jdbc.queryForObject(countSql, params, (rs, i) ->
                new Counts(rs.getLong("total_rooms"), rs.getLong("reported_rooms"), rs.getLong("offline_rooms")));
        if (counts == null) throw new IllegalStateException("Offline room count returned no aggregate.");
        if (export && counts.offlineCount() > MAX_EXPORT_ROWS) {
            throw new com.tamsen.rfidreport.exception.CustomMessageException(
                    org.springframework.http.HttpStatus.PAYLOAD_TOO_LARGE, "REPORT-EXPORT-413",
                    "Too many matching rooms to export. Narrow the filters to at most "
                            + MAX_EXPORT_ROWS + " rooms.");
        }
        List<Room> rows = counts.offlineCount() <= (long) page * size ? List.of()
                : jdbc.query(pageSql, params, (rs, i) -> readRoom(rs));
        return new Result(rows, counts.offlineCount(), page, size, counts, fromDate, toDate, BUSINESS_ZONE.getId());
    }

    private static Room readRoom(java.sql.ResultSet rs) throws java.sql.SQLException {
        Timestamp last = rs.getTimestamp("last_punch");
        return new Room(rs.getLong("location_id"), rs.getString("location"), rs.getString("tower"),
                rs.getString("room_number"), last == null ? null : last.toLocalDateTime());
    }
}
