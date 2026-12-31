package com.tamsen.rfidreport.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tamsen.rfidreport.exception.CustomMessageException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.BadSqlGrammarException;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

import static com.tamsen.rfidreport.service.ReportLocationScopeService.*;
import static com.tamsen.rfidreport.service.ReportDynamicTowerCalculator.*;

/**
 * Explicit single-day preparation of the approved nullable payload. Not used by
 * GET, startup, scheduler, legacy report or email code. Never creates legacy
 * summary records or rewrites any legacy column.
 */
@Service
public class ReportDynamicRollupService {
    static final int MAX_PUNCHES = 200_000;
    static final int MAX_EMPLOYEES = 10_000;
    static final int VERSION = 1;

    static final String OWNED = """
            SELECT m.id, m.location, o.company_id, o.branch_id
            """ + VALID_OWNERSHIP + SCOPE_PREDICATE + """
              AND m.id = :locationId AND o.verified_from <= :date
            """;

    static final String RAW = """
            SELECT e.employee_no, e.name, e.designation, e.tower,
                   FLOOR(TIME_TO_SEC(e.time_from_device)) AS actual_second
            FROM main e
            WHERE e.client_code = CONVERT(:clientCode USING utf8) COLLATE utf8_unicode_ci
              AND BINARY e.client_code = BINARY :clientCode
              AND e.location = CONVERT(:location USING utf8) COLLATE utf8_unicode_ci
              AND BINARY e.location = BINARY :location
              AND e.date = :date
            LIMIT :rawLimit
            """;

    static final String DAILY_WHERE = """
            WHERE client_code = :clientCode AND location = :location
              AND BINARY client_code = BINARY :clientCode
              AND BINARY location = BINARY :location AND report_date = :date
            """;
    static final String DAILY = "SELECT id, employee_id FROM report_daily_summary " + DAILY_WHERE;
    static final String WRITE = "UPDATE report_daily_summary SET tower_counts_json = :payload " + DAILY_WHERE
            + " AND id = :rowId AND BINARY employee_id = BINARY :employeeId";

    private final NamedParameterJdbcTemplate jdbc;
    private final ReportLocationScopeService scopes;
    private final SummaryService legacy;
    private final ObjectMapper json;
    private final boolean writesEnabled;

    public ReportDynamicRollupService(NamedParameterJdbcTemplate jdbc, ReportLocationScopeService scopes,
                                      SummaryService legacy, ObjectMapper json,
                                      @Value("${report.dynamic-rollup.writes-enabled:false}") boolean writesEnabled) {
        this.jdbc = jdbc;
        this.scopes = scopes;
        this.legacy = legacy;
        this.json = json;
        this.writesEnabled = writesEnabled;
    }

    public record Status(boolean schemaReady, boolean writesEnabled, int version) {}
    public record Request(long locationId, LocalDate date, List<Long> confirmedTowerIds, boolean confirmedHistory) {}
    public record Result(long locationId, LocalDate date, int employees, int rawRows, int towers, boolean written) {}
    record Owner(long id, String location, long companyId, long branchId) {}
    record Stored(long id, String employeeId) {}
    record Payload(int version, long tenantId, long companyId, long branchId, long locationId,
                   String date, String batch, int employeeCount, String preparedAt, String name, String designation,
                   Map<Long, Long> towerCounts, Map<Long, String> towerLabels,
                   long total, long expected, long missing, long raw) {}

    @Transactional(readOnly = true)
    public Status status(long tenantId) {
        scopes.configurationScope(tenantId, "view");
        boolean ready = scopes.schemaReady() && payloadReady();
        return new Status(ready, ready && writesEnabled, VERSION);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ, timeout = 90)
    public Result preview(long tenantId, Request request) {
        return prepare(tenantId, request, false);
    }

    @Transactional(isolation = Isolation.REPEATABLE_READ, timeout = 90)
    public Result write(long tenantId, Request request) {
        return prepare(tenantId, request, true);
    }

    private boolean payloadReady() {
        try {
            jdbc.queryForList("SELECT tower_counts_json FROM report_daily_summary LIMIT 0",
                    new MapSqlParameterSource());
            return true;
        } catch (BadSqlGrammarException ex) {
            return false;
        }
    }

    private Result prepare(long tenantId, Request req, boolean write) {
        Scope scope = scopes.configurationScope(tenantId, write ? "edit" : "view");
        if (write && !writesEnabled)
            throw denied("Dynamic rollup preparation writes are disabled.");
        if (req == null || req.locationId() <= 0 || !req.confirmedHistory())
            throw invalid("Confirm the exact historical tower set for one verified location and day.");
        validateBusinessDate(req.date());
        if (!req.date().isBefore(today()))
            throw invalid("Prepare only a completed business day.");
        if (req.confirmedTowerIds() == null || req.confirmedTowerIds().isEmpty()
                || req.confirmedTowerIds().size() > MAX_TOWERS
                || req.confirmedTowerIds().stream().anyMatch(id -> id == null || id <= 0)
                || new HashSet<>(req.confirmedTowerIds()).size() != req.confirmedTowerIds().size())
            throw invalid("Select unique confirmed tower IDs (maximum 100).");
        scopes.requireSchema();
        if (!payloadReady()) throw new CustomMessageException(HttpStatus.SERVICE_UNAVAILABLE,
                "REPORT-DYNAMIC-503", "Approved dynamic rollup column is not installed.");
        MapSqlParameterSource p = scope.params().addValue("locationId", req.locationId())
                .addValue("date", req.date()).addValue("towerIds", req.confirmedTowerIds())
                .addValue("rawLimit", MAX_PUNCHES + 1).addValue("employeeLimit", MAX_EMPLOYEES + 1);
        List<Owner> owners = jdbc.query(OWNED, p,
                (rs, i) -> new Owner(rs.getLong(1), rs.getString(2), rs.getLong(3), rs.getLong(4)));
        if (owners.size() != 1) throw denied("Location is not verified in this tenant for that date.");
        Owner owner = owners.get(0);
        p.addValue("location", owner.location());
        List<Tower> towers = jdbc.query("""
                SELECT t.id, t.tower
                FROM client_location_tower_master t
                WHERE t.client_code = :clientCode AND t.location = :location
                  AND BINARY t.client_code = BINARY :clientCode
                  AND BINARY t.location = BINARY :location
                  AND t.id IN (:towerIds)
                ORDER BY t.id
                """, p, (rs, i) -> new Tower(rs.getLong(1), rs.getString(2)));
        if (towers.size() != req.confirmedTowerIds().size())
            throw denied("A confirmed tower does not belong to the verified location.");

        // Explicitly lock only this day's existing rollup rows on the write path.
        // Rollup row set must precisely match calculated employee IDs. No insert,
        // destructive reconciliation, or guessing based on old A-E values.
        List<Stored> stored = jdbc.query(DAILY + " ORDER BY id LIMIT :employeeLimit" + (write ? " FOR UPDATE" : ""),
                p, (rs, i) -> new Stored(rs.getLong(1), rs.getString(2)));
        if (stored.isEmpty() || stored.size() > MAX_EMPLOYEES)
            throw conflict("No bounded existing daily summary is available for this location/day.");
        List<Punch> raw = jdbc.query(RAW, p, (rs, i) -> {
            int seconds = rs.getInt("actual_second");
            Integer actual = rs.wasNull() ? null : seconds;
            return new Punch(rs.getString("employee_no"), rs.getString("name"),
                    rs.getString("designation"), rs.getString("tower"), actual);
        });
        if (raw.isEmpty() || raw.size() > MAX_PUNCHES)
            throw conflict("Raw history is unavailable or exceeds the single-day preparation cap.");
        List<Employee> calculated;
        try {
            calculated = ReportDynamicTowerCalculator.calculate(raw, towers,
                    d -> SummaryService.swipeFrequency.getOrDefault(legacy.normalizeDesignation(d),
                            SummaryService.swipeFrequency.get("UNKNOWN")).toMinutes());
        } catch (IllegalArgumentException ex) {
            throw conflict(ex.getMessage());
        }
        Map<String, Stored> rows = new HashMap<>();
        for (Stored row : stored) {
            if (row.employeeId() == null || row.employeeId().isBlank()
                    || rows.putIfAbsent(row.employeeId(), row) != null)
                throw conflict("Existing daily summary identity is ambiguous.");
        }
        if (calculated.isEmpty() || calculated.size() != rows.size()
                || calculated.stream().anyMatch(e -> !rows.containsKey(e.employeeId())))
            throw conflict("Raw employee identities and existing daily summary rows do not match; no payload written.");

        if (write) {
            Map<Long, String> labels = towers.stream().collect(Collectors.toMap(Tower::id, Tower::label,
                    (a, b) -> a, LinkedHashMap::new));
            String batch = UUID.randomUUID().toString();
            String preparedAt = Instant.now().toString();
            // Serialize every row before writing, so calculation/encoding errors
            // cannot leave a partially prepared day.
            List<MapSqlParameterSource> parameters = new ArrayList<>();
            for (Employee e : calculated) {
                Payload payload = new Payload(VERSION, tenantId, owner.companyId(), owner.branchId(),
                        owner.id(), req.date().toString(), batch, calculated.size(), preparedAt,
                        e.name(), e.designation(), e.towerCounts(), labels,
                        e.total(), e.expected(), e.missing(), e.raw());
                try {
                    var row = new MapSqlParameterSource(p.getValues())
                            .addValue("rowId", rows.get(e.employeeId()).id())
                            .addValue("employeeId", e.employeeId())
                            .addValue("payload", json.writeValueAsString(payload));
                    parameters.add(row);
                } catch (JsonProcessingException ex) {
                    throw conflict("Unable to encode the complete dynamic rollup.");
                }
            }
            int[] updated = jdbc.batchUpdate(WRITE, parameters.toArray(MapSqlParameterSource[]::new));
            if (updated.length != calculated.size()
                    || Arrays.stream(updated).anyMatch(n -> n != 1 && n != java.sql.Statement.SUCCESS_NO_INFO))
                throw conflict("Daily summary changed during preparation; retry after the scheduler completes.");
        }
        return new Result(owner.id(), req.date(), calculated.size(), raw.size(), towers.size(), write);
    }

    private static CustomMessageException conflict(String message) {
        return new CustomMessageException(HttpStatus.CONFLICT, "REPORT-DYNAMIC-409", message);
    }
}
