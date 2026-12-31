package com.tamsen.rfidreport.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tamsen.rfidreport.exception.CustomMessageException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;

import static com.tamsen.rfidreport.service.ReportLocationScopeService.*;

/**
 * Read-only scoped prepared daily payload. Legacy columns are not interpreted
 * as dynamic tower counts. No automatic build on report GET or export.
 */
@Service
public class ReportDynamicSummaryService {
    static final String PERMITTED = """
            SELECT m.id AS location_id, m.location, o.company_id, o.branch_id,
                   o.source_client_code, o.verified_from
            """ + VALID_OWNERSHIP + SCOPE_PREDICATE + """
              AND o.verified_from <= :toDate AND (:locationId IS NULL OR m.id = :locationId)
            """;

    static final String SOURCE = """
            WITH RECURSIVE days AS (
                SELECT CAST(:fromDate AS DATE) AS business_date
                UNION ALL SELECT DATE_ADD(business_date, INTERVAL 1 DAY)
                FROM days WHERE business_date < :toDate
            ), permitted AS (
            """ + PERMITTED + """
            ), scoped AS (
                SELECT p.location_id, p.location, p.company_id, p.branch_id,
                       r.employee_id, r.report_date,
                       CASE WHEN JSON_VALID(r.tower_counts_json) = 1 THEN r.tower_counts_json ELSE NULL END AS payload
                FROM permitted p
                JOIN report_daily_summary r ON r.client_code = :clientCode
                     AND BINARY r.client_code = BINARY p.source_client_code
                     AND BINARY r.location = BINARY p.location
                WHERE r.report_date BETWEEN :fromDate AND :toDate
                  AND r.report_date >= p.verified_from
            ), decoded AS (
                SELECT s.*,
                    JSON_UNQUOTE(JSON_EXTRACT(payload, '$.name')) AS employee_name,
                    JSON_UNQUOTE(JSON_EXTRACT(payload, '$.designation')) AS designation,
                    JSON_UNQUOTE(JSON_EXTRACT(payload, '$.batch')) AS batch_key,
                    CAST(JSON_UNQUOTE(JSON_EXTRACT(payload, '$.employeeCount')) AS SIGNED) AS batch_count,
                    CAST(JSON_UNQUOTE(JSON_EXTRACT(payload, '$.total')) AS SIGNED) AS actual_all,
                    CAST(JSON_UNQUOTE(JSON_EXTRACT(payload, '$.expected')) AS SIGNED) AS expected_all,
                    CAST(JSON_UNQUOTE(JSON_EXTRACT(payload, '$.missing')) AS SIGNED) AS missing_all,
                    CAST(JSON_UNQUOTE(JSON_EXTRACT(payload, '$.raw')) AS SIGNED) AS raw_count,
                    CAST(JSON_UNQUOTE(JSON_EXTRACT(payload, :towerPath)) AS SIGNED) AS actual_tower,
                    CASE WHEN JSON_UNQUOTE(JSON_EXTRACT(payload, '$.version')) = '1'
                      AND JSON_UNQUOTE(JSON_EXTRACT(payload, '$.tenantId')) = CAST(:tenantId AS CHAR)
                      AND JSON_UNQUOTE(JSON_EXTRACT(payload, '$.companyId')) = CAST(company_id AS CHAR)
                      AND JSON_UNQUOTE(JSON_EXTRACT(payload, '$.branchId')) = CAST(branch_id AS CHAR)
                      AND JSON_UNQUOTE(JSON_EXTRACT(payload, '$.locationId')) = CAST(location_id AS CHAR)
                      AND JSON_UNQUOTE(JSON_EXTRACT(payload, '$.date')) = CAST(report_date AS CHAR)
                      AND JSON_TYPE(JSON_EXTRACT(payload, '$.batch')) = 'STRING'
                      AND JSON_TYPE(JSON_EXTRACT(payload, '$.name')) = 'STRING'
                      AND JSON_TYPE(JSON_EXTRACT(payload, '$.designation')) = 'STRING'
                      AND JSON_TYPE(JSON_EXTRACT(payload, '$.employeeCount')) = 'INTEGER'
                      AND JSON_TYPE(JSON_EXTRACT(payload, '$.total')) = 'INTEGER'
                      AND JSON_TYPE(JSON_EXTRACT(payload, '$.expected')) = 'INTEGER'
                      AND JSON_TYPE(JSON_EXTRACT(payload, '$.missing')) = 'INTEGER'
                      AND JSON_TYPE(JSON_EXTRACT(payload, '$.raw')) = 'INTEGER'
                      AND JSON_TYPE(JSON_EXTRACT(payload, '$.towerCounts')) = 'OBJECT'
                      AND JSON_TYPE(JSON_EXTRACT(payload, '$.towerLabels')) = 'OBJECT'
                      AND CAST(JSON_UNQUOTE(JSON_EXTRACT(payload, '$.employeeCount')) AS SIGNED) > 0
                      AND CAST(JSON_UNQUOTE(JSON_EXTRACT(payload, '$.total')) AS SIGNED) >= 0
                      AND CAST(JSON_UNQUOTE(JSON_EXTRACT(payload, '$.expected')) AS SIGNED) >= 0
                      AND CAST(JSON_UNQUOTE(JSON_EXTRACT(payload, '$.missing')) AS SIGNED) >= 0
                      AND CAST(JSON_UNQUOTE(JSON_EXTRACT(payload, '$.raw')) AS SIGNED) >= 0
                      AND (:towerId IS NULL OR (JSON_TYPE(JSON_EXTRACT(payload, :towerPath)) = 'INTEGER'
                        AND CAST(JSON_UNQUOTE(JSON_EXTRACT(payload, :towerPath)) AS SIGNED) >= 0))
                      THEN 1 ELSE 0 END AS eligible
                FROM scoped s
            )
            """;

    // Every permitted location-day must have the complete same batch; the
    // expected row count in the payload detects deletion/partial replacement.
    // A day with no stored rows has unknown coverage, never fabricated zero.
    static final String COVERAGE = SOURCE + """
            , day_quality AS (
                SELECT location_id, report_date,
                    CASE WHEN COUNT(*) = SUM(eligible)
                          AND COUNT(*) = MIN(batch_count) AND COUNT(*) = MAX(batch_count)
                          AND MIN(batch_key) = MAX(batch_key)
                         THEN 1 ELSE 0 END AS ready
                FROM decoded GROUP BY location_id, report_date
            )
            SELECT COUNT(*) AS planned, COALESCE(SUM(q.ready),0) AS prepared
            FROM permitted p CROSS JOIN days d
            LEFT JOIN day_quality q ON q.location_id = p.location_id AND q.report_date = d.business_date
            """;

    static final String GROUPED = SOURCE + """
            , daily AS (
                SELECT d.*,
                    ROW_NUMBER() OVER (PARTITION BY location_id, BINARY employee_id ORDER BY report_date DESC) AS recent,
                    CASE WHEN :towerId IS NULL THEN actual_all ELSE actual_tower END AS actual,
                    CASE WHEN :towerId IS NULL THEN expected_all ELSE 1 END AS expected,
                    CASE WHEN :towerId IS NULL THEN missing_all
                         ELSE GREATEST(1 - CAST(actual_tower AS SIGNED),0) END AS missing
                FROM decoded d WHERE eligible = 1
            ), grouped AS (
                SELECT location_id, MIN(location) AS location,
                       MIN(employee_id) AS employee_id,
                       MAX(CASE WHEN recent = 1 THEN employee_name END) AS employee_name,
                       MAX(CASE WHEN recent = 1 THEN designation END) AS designation,
                       COUNT(*) AS employee_days, SUM(actual) AS actual,
                       SUM(expected) AS expected, SUM(missing) AS missing, SUM(raw_count) AS raw_count
                FROM daily GROUP BY location_id, BINARY employee_id
            )
            """;
    static final String FILTERED = """
            FROM grouped
            WHERE (:employeeId = '' OR BINARY employee_id = BINARY :employeeId)
              AND (:employeeSearch = '' OR employee_id LIKE :prefix ESCAPE '!'
                   OR employee_name LIKE :prefix ESCAPE '!')
            """;
    static final String COUNT = GROUPED + "SELECT COUNT(*) " + FILTERED;
    static final String PAGE = GROUPED + """
            SELECT location_id, location, employee_id, employee_name, designation, employee_days,
                   actual, expected, missing, raw_count
            """ + FILTERED + """
            ORDER BY (CAST(expected AS SIGNED) - CAST(actual AS SIGNED)) DESC,
                     actual, location_id, BINARY employee_id
            LIMIT :limit OFFSET :offset
            """;

    public record Filter(long tenantId, Long companyId, Long branchId, Long locationId, Long towerId,
                         LocalDate fromDate, LocalDate toDate, String employeeId, String employeeSearch) {}
    public record Coverage(long plannedLocationDays, long preparedLocationDays) {
        public boolean isReady() { return plannedLocationDays > 0 && plannedLocationDays == preparedLocationDays; }
    }
    public record TowerCount(long towerId, String label, Long count, int coveredDays) {}
    public record Row(long locationId, String location, String employeeId, String employeeName, String designation,
                      int employeeDays, long total, long expected, long missing, long rawCount,
                      List<TowerCount> towers) {}
    public record Result(List<Row> rows, Long total, int page, int size, boolean ready, Coverage coverage,
                         LocalDate fromDate, LocalDate toDate, String timeZone) {}
    record Key(long locationId, String employeeId) {}
    record Head(Key key, String location, String name, String designation, int days,
                long total, long expected, long missing, long raw) {}
    record Detail(Key key, String payload) {}
    private static final class TowerSum {
        String label;
        long count;
        int days;
    }

    private final NamedParameterJdbcTemplate jdbc;
    private final ReportLocationScopeService scopes;
    private final ObjectMapper json;
    public ReportDynamicSummaryService(NamedParameterJdbcTemplate jdbc, ReportLocationScopeService scopes,
                                       ObjectMapper json) {
        this.jdbc = jdbc;
        this.scopes = scopes;
        this.json = json;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ, timeout = 90)
    public Result list(Filter filter, int page, int size) {
        validatePage(page, size);
        return query(filter, page, size, false);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ, timeout = 90)
    public Result exportRows(Filter filter) {
        return query(filter, 0, ReportTabularExportService.MAX_ROWS, true);
    }

    private Result query(Filter f, int page, int size, boolean export) {
        validateBusinessDate(f.fromDate());
        validateBusinessDate(f.toDate());
        if (f.toDate().isBefore(f.fromDate()) || ChronoUnit.DAYS.between(f.fromDate(), f.toDate()) > 30)
            throw invalid("Choose at most 31 inclusive business days.");
        if ((f.locationId() != null && f.locationId() <= 0)
                || (f.towerId() != null && (f.towerId() <= 0 || f.locationId() == null)))
            throw invalid("Select a specific location before selecting a tower.");
        String employee = clean(f.employeeId(), 50);
        String search = clean(f.employeeSearch(), 100);
        Scope scope = scopes.resolve(f.tenantId(), f.companyId(), f.branchId(), "view");
        scopes.requireSchema();
        MapSqlParameterSource p = scope.params().addValue("locationId", f.locationId(), java.sql.Types.BIGINT)
                .addValue("towerId", f.towerId(), java.sql.Types.BIGINT)
                .addValue("fromDate", f.fromDate()).addValue("toDate", f.toDate())
                .addValue("employeeId", employee).addValue("employeeSearch", search)
                .addValue("prefix", ReportDesignationRoomService.prefix(search))
                .addValue("towerPath", "$.towerCounts.\"" + (f.towerId() == null ? 0L : f.towerId()) + "\"")
                .addValue("limit", size).addValue("offset", (long) page * size);
        if (f.locationId() != null) {
            Long owned = jdbc.queryForObject("SELECT COUNT(*) FROM (" + PERMITTED + ") p", p, Long.class);
            if (owned == null || owned != 1) throw denied("Location is not permitted for this period.");
        }
        if (f.towerId() != null) {
            Long owned = jdbc.queryForObject("""
                    SELECT COUNT(*) FROM (
                    """ + PERMITTED + """
                    ) p JOIN client_location_tower_master t
                      ON BINARY t.client_code = BINARY p.source_client_code
                     AND BINARY t.location = BINARY p.location
                    WHERE t.id = :towerId
                    """, p, Long.class);
            if (owned == null || owned != 1) throw denied("Tower is not in the permitted location.");
        }
        Coverage coverage = jdbc.queryForObject(COVERAGE, p,
                (rs, i) -> new Coverage(rs.getLong("planned"), rs.getLong("prepared")));
        if (coverage == null) throw unavailable();
        if (!coverage.isReady()) {
            if (export) throw new CustomMessageException(HttpStatus.CONFLICT,
                    "REPORT-DYNAMIC-409", "The complete requested history is not prepared. Export is unavailable.");
            return result(f, List.of(), null, page, size, false, coverage);
        }
        Long total = jdbc.queryForObject(COUNT, p, Long.class);
        if (total == null) throw unavailable();
        if (export && total > ReportTabularExportService.MAX_ROWS)
            throw new CustomMessageException(HttpStatus.PAYLOAD_TOO_LARGE, "REPORT-EXPORT-413",
                    "Too many matching rows. Narrow the filters before exporting.");
        if (total <= (long) page * size) return result(f, List.of(), total, page, size, true, coverage);
        List<Head> heads = jdbc.query(PAGE, p, (rs, i) -> new Head(
                new Key(rs.getLong("location_id"), rs.getString("employee_id")), rs.getString("location"),
                rs.getString("employee_name"), rs.getString("designation"), rs.getInt("employee_days"),
                rs.getLong("actual"), rs.getLong("expected"), rs.getLong("missing"), rs.getLong("raw_count")));
        // Fetch only daily payloads for keys in the already authorized DB page.
        // Chunk exports too; no arbitrary raw label is interpolated as SQL.
        List<Row> rows = new ArrayList<>();
        for (int start = 0; start < heads.size(); start += MAX_PAGE_SIZE) {
            List<Head> chunk = heads.subList(start, Math.min(heads.size(), start + MAX_PAGE_SIZE));
            rows.addAll(details(f, p, chunk));
        }
        return result(f, List.copyOf(rows), total, page, size, true, coverage);
    }

    private List<Row> details(Filter f, MapSqlParameterSource source, List<Head> heads) {
        var p = new MapSqlParameterSource(source.getValues())
                .addValue("detailLimit", heads.size() * 31 + 1);
        List<String> clauses = new ArrayList<>();
        Map<Key, Map<Long, TowerSum>> sums = new HashMap<>();
        Map<Key, Integer> days = new HashMap<>();
        for (int i = 0; i < heads.size(); i++) {
            Key key = heads.get(i).key();
            p.addValue("detailLoc" + i, key.locationId()).addValue("detailEmp" + i, key.employeeId());
            clauses.add("(location_id = :detailLoc" + i + " AND BINARY employee_id = BINARY :detailEmp" + i + ")");
            sums.put(key, new TreeMap<>());
        }
        List<Detail> details = jdbc.query(SOURCE + """
                SELECT location_id, employee_id, payload FROM decoded
                WHERE eligible = 1 AND (
                """ + String.join(" OR ", clauses) + """
                ) ORDER BY location_id, BINARY employee_id, report_date
                LIMIT :detailLimit
                """, p, (rs, i) -> new Detail(new Key(rs.getLong(1), rs.getString(2)), rs.getString(3)));
        if (details.size() > heads.size() * 31) throw unavailable();
        for (Detail detail : details) {
            Map<Long, TowerSum> towers = sums.get(detail.key());
            if (towers == null) throw unavailable();
            days.merge(detail.key(), 1, Integer::sum);
            try {
                JsonNode payload = json.readTree(detail.payload());
                JsonNode counts = payload.path("towerCounts");
                JsonNode labels = payload.path("towerLabels");
                if (!counts.isObject() || !labels.isObject() || counts.isEmpty()
                        || counts.size() > ReportDynamicTowerCalculator.MAX_TOWERS || labels.size() != counts.size())
                    throw unavailable();
                long actual = 0;
                var it = counts.fields();
                while (it.hasNext()) {
                    var item = it.next();
                    long id = Long.parseLong(item.getKey());
                    JsonNode label = labels.path(item.getKey());
                    if (id <= 0 || !label.isTextual() || label.asText().isBlank()
                            || !item.getValue().isIntegralNumber() || !item.getValue().canConvertToLong()
                            || item.getValue().longValue() < 0)
                        throw unavailable();
                    long count = item.getValue().longValue();
                    actual = Math.addExact(actual, count);
                    if (f.towerId() != null && f.towerId() != id) continue;
                    TowerSum sum = towers.computeIfAbsent(id, ignored -> new TowerSum());
                    sum.label = label.asText();
                    sum.count = Math.addExact(sum.count, count);
                    sum.days++;
                }
                if (actual != nonnegative(payload.path("total"))
                        || nonnegative(payload.path("missing")) != Math.max(nonnegative(payload.path("expected")) - actual, 0)) throw unavailable();
                nonnegative(payload.path("raw"));
            } catch (CustomMessageException ex) {
                throw ex;
            } catch (Exception ex) {
                throw unavailable();
            }
        }
        List<Row> rows = new ArrayList<>();
        for (Head h : heads) {
            if (days.getOrDefault(h.key(), 0) != h.days()) throw unavailable();
            Map<Long, TowerSum> towers = sums.get(h.key());
            List<TowerCount> values = towers.entrySet().stream().map(e -> new TowerCount(
                    e.getKey(), e.getValue().label,
                    e.getValue().days == h.days() ? e.getValue().count : null, e.getValue().days)).toList();
            if (f.towerId() != null && (values.size() != 1 || values.get(0).count() == null))
                throw unavailable();
            rows.add(new Row(h.key().locationId(), h.location(), h.key().employeeId(), h.name(),
                    h.designation(), h.days(), h.total(), h.expected(), h.missing(), h.raw(), values));
        }
        return rows;
    }

    private static long nonnegative(JsonNode node) {
        if (!node.isIntegralNumber() || !node.canConvertToLong() || node.longValue() < 0) throw unavailable();
        return node.longValue();
    }

    private static String clean(String raw, int max) {
        String value = raw == null ? "" : raw.trim();
        if (value.length() > max) throw invalid("Employee filter is too long.");
        return value;
    }
    private static Result result(Filter f, List<Row> rows, Long total, int page, int size,
                                 boolean ready, Coverage coverage) {
        return new Result(rows, total, page, size, ready, coverage, f.fromDate(), f.toDate(), BUSINESS_ZONE.getId());
    }
    private static CustomMessageException unavailable() {
        return new CustomMessageException(HttpStatus.SERVICE_UNAVAILABLE,
                "REPORT-DYNAMIC-503", "Prepared summary is incomplete or inconsistent. Contact your administrator.");
    }
}
