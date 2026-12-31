package com.tamsen.rfidreport.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.tamsen.rfidreport.exception.CustomMessageException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.BadSqlGrammarException;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.*;
import java.util.stream.Collectors;

import static com.tamsen.rfidreport.service.ReportLocationScopeService.*;
import static com.tamsen.rfidreport.service.ReportDynamicTowerCalculator.*;

/**
 * Explicit preparation and internal scheduler-only completed-day refresh of the
 * approved nullable payload. Never writes on GET, creates legacy summary rows,
 * or rewrites legacy columns.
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

    static final int AUTO_MAX_RECENT_DAYS = 7;
    // No request/session security context is fabricated for scheduling. Only an
    // exact currently valid source ownership can yield a system refresh plan.
    static final String SCHEDULED_OWNER = """
            SELECT o.tenant_id, m.id, m.location, o.company_id, o.branch_id,
                   m.created_at AS master_created, m.updated_at AS master_updated,
                   o.created_at AS owner_created, o.updated_at AS owner_updated
            """ + VALID_OWNERSHIP + """
            WHERE o.source_client_code = :clientCode AND o.source_location = :location
              AND BINARY o.source_client_code = BINARY :clientCode
              AND BINARY o.source_location = BINARY :location
              AND m.is_active = 1 AND o.config_active = 1
              AND o.verified_from <= :date
            FOR UPDATE
            """;
    static final String SCHEDULED_TOWERS = """
            SELECT t.id, t.tower, t.is_active, t.created_at, t.updated_at
            FROM client_location_tower_master t
            WHERE t.client_code = :clientCode AND t.location = :location
              AND BINARY t.client_code = BINARY :clientCode
              AND BINARY t.location = BINARY :location
            ORDER BY t.id LIMIT :towerLimit FOR UPDATE
            """;
    static final String SCHEDULED_ROWS = "SELECT id, employee_id, tower_counts_json FROM report_daily_summary "
            + DAILY_WHERE + " ORDER BY id LIMIT :employeeLimit FOR UPDATE";

    private final NamedParameterJdbcTemplate jdbc;
    private final ReportLocationScopeService scopes;
    private final SummaryService legacy;
    private final ObjectMapper json;
    private final boolean writesEnabled;
    @Value("${report.dynamic-rollup.auto-enabled:false}") private boolean autoEnabled;
    @Value("${report.dynamic-rollup.auto-from-date:}") private String autoFromDate;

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
    record ScheduledOwner(long tenantId, Owner owner, LocalDateTime masterCreated, LocalDateTime masterUpdated,
                          LocalDateTime ownerCreated, LocalDateTime ownerUpdated) {}
    record ScheduledTower(long id, String label, boolean active, LocalDateTime created, LocalDateTime updated) {}
    record ScheduledRow(long id, String employeeId, String payload) {}
    public record RefreshPlan(String clientCode, String location, LocalDate date, long tenantId,
                              long locationId, long companyId, long branchId, Map<Long,String> towerLabels,
                              boolean priorConfirmed) {
        public RefreshPlan { towerLabels = Map.copyOf(towerLabels); }
    }
    public record Replacement(RefreshPlan plan, Set<Long> rowIds) {
        public Replacement { rowIds = Set.copyOf(rowIds); }
    }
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
        List<Tower> towers = confirmedTowers(p, req.confirmedTowerIds());
        return calculate(tenantId, req.date(), p, owner, towers, write);
    }

    private List<Tower> confirmedTowers(MapSqlParameterSource p, Collection<Long> ids) {
        return confirmedTowers(p, ids, false);
    }

    private List<Tower> confirmedTowers(MapSqlParameterSource p, Collection<Long> ids, boolean lock) {
        p.addValue("towerIds", ids);
        List<Tower> towers = jdbc.query("""
                SELECT t.id, t.tower
                FROM client_location_tower_master t
                WHERE t.client_code = :clientCode AND t.location = :location
                  AND BINARY t.client_code = BINARY :clientCode
                  AND BINARY t.location = BINARY :location
                  AND t.id IN (:towerIds)
                ORDER BY t.id
                """ + (lock ? " FOR UPDATE" : ""), p, (rs, i) -> new Tower(rs.getLong(1), rs.getString(2)));
        if (towers.size() != ids.size())
            throw denied("A confirmed tower does not belong to the verified location.");

        return towers;
    }

    private Result calculate(long tenantId, LocalDate date, MapSqlParameterSource p, Owner owner,
                             List<Tower> towers, boolean write) {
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
                        owner.id(), date.toString(), batch, calculated.size(), preparedAt,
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
        return new Result(owner.id(), date, calculated.size(), raw.size(), towers.size(), write);
    }


    /**
     * Captured only by the scheduler-specific legacy producer immediately before
     * its replacement. Caller holds the legacy transaction; a snapshot is
     * confirmation metadata, never old counts. No new historical inference.
     */
    public RefreshPlan captureScheduled(String clientCode, String location, LocalDate date) {
        if (!org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()
                || !eligibleDate(date) || clientCode == null || clientCode.isBlank()
                || location == null || location.isBlank()) return null;
        if (!scopes.schemaReady() || !payloadReady()) return null;
        var p = scheduleParams(clientCode, location, date);
        ScheduledOwner owner = scheduledOwner(p);
        if (owner == null) return null;
        List<ScheduledRow> rows = scheduledRows(p);
        if (rows.size() > MAX_EMPLOYEES) return null;
        boolean hasPayload = rows.stream().anyMatch(r -> r.payload() != null);
        Map<Long,String> labels;
        if (hasPayload) {
            labels = priorLabels(rows, owner, date);
            if (labels == null || !labels.equals(towerLabels(confirmedTowers(p, labels.keySet(), true)))) return null;
        } else {
            if (!prospectiveDate(date)) return null;
            labels = prospectiveLabels(p, owner, date);
            if (labels == null) return null;
        }
        return new RefreshPlan(clientCode, location, date, owner.tenantId(), owner.owner().id(),
                owner.owner().companyId(), owner.owner().branchId(), labels, hasPayload);
    }

    /**
     * Separate transaction AFTER the scheduled legacy replacement commits.
     * New row IDs bind the plan to that exact replacement. Never clobber a
     * concurrent manual preparation or a more recent replacement. Legacy
     * commit is not rolled back on report-only failure; NULL is unavailable.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, isolation = Isolation.REPEATABLE_READ, timeout = 90)
    public boolean refreshScheduled(Replacement replacement) {
        if (replacement == null || !eligibleDate(replacement.plan().date())
                || replacement.rowIds().isEmpty() || replacement.rowIds().size() > MAX_EMPLOYEES) return false;
        RefreshPlan plan = replacement.plan();
        if (!scopes.schemaReady() || !payloadReady()) return false;
        var p = scheduleParams(plan.clientCode(), plan.location(), plan.date());
        ScheduledOwner owner = scheduledOwner(p);
        if (owner == null || owner.tenantId() != plan.tenantId()
                || owner.owner().id() != plan.locationId() || owner.owner().companyId() != plan.companyId()
                || owner.owner().branchId() != plan.branchId()) return false;
        List<ScheduledRow> rows = scheduledRows(p);
        if (rows.size() != replacement.rowIds().size()
                || rows.stream().anyMatch(r -> r.payload() != null || !replacement.rowIds().contains(r.id()))) return false;
        List<Tower> towers = confirmedTowers(p, plan.towerLabels().keySet(), true);
        if (!plan.towerLabels().equals(towerLabels(towers))) return false;
        if (!plan.priorConfirmed() && (!prospectiveDate(plan.date())
                || !plan.towerLabels().equals(prospectiveLabels(p, owner, plan.date())))) return false;
        calculate(plan.tenantId(), plan.date(), p, owner.owner(), towers, true);
        return true;
    }

    private boolean eligibleDate(LocalDate date) {
        return autoEnabled && date != null && date.isBefore(today())
                && !date.isBefore(today().minusDays(AUTO_MAX_RECENT_DAYS));
    }

    private boolean prospectiveDate(LocalDate date) {
        if (autoFromDate == null || autoFromDate.isBlank()) return false;
        try { return !date.isBefore(LocalDate.parse(autoFromDate)); }
        catch (java.time.format.DateTimeParseException ex) { return false; }
    }

    private static MapSqlParameterSource scheduleParams(String clientCode, String location, LocalDate date) {
        return new MapSqlParameterSource("clientCode", clientCode).addValue("location", location)
                .addValue("date", date).addValue("towerLimit", MAX_TOWERS+1)
                .addValue("rawLimit", MAX_PUNCHES+1).addValue("employeeLimit", MAX_EMPLOYEES+1);
    }

    private ScheduledOwner scheduledOwner(MapSqlParameterSource p) {
        List<ScheduledOwner> owners = jdbc.query(SCHEDULED_OWNER, p, (rs,i) -> new ScheduledOwner(
                rs.getLong(1), new Owner(rs.getLong(2), rs.getString(3), rs.getLong(4), rs.getLong(5)),
                dateTime(rs,"master_created"), dateTime(rs,"master_updated"),
                dateTime(rs,"owner_created"), dateTime(rs,"owner_updated")));
        return owners.size() == 1 ? owners.get(0) : null;
    }

    private static LocalDateTime dateTime(ResultSet rs, String column) throws SQLException {
        java.sql.Timestamp ts = rs.getTimestamp(column);
        return ts == null ? null : ts.toLocalDateTime();
    }

    private List<ScheduledRow> scheduledRows(MapSqlParameterSource p) {
        return jdbc.query(SCHEDULED_ROWS,p,(rs,i) -> new ScheduledRow(rs.getLong(1),rs.getString(2),rs.getString(3)));
    }

    private Map<Long,String> prospectiveLabels(MapSqlParameterSource p, ScheduledOwner owner, LocalDate date) {
        LocalDateTime start = date.atStartOfDay();
        if (!unchanged(start, owner.masterCreated(),owner.masterUpdated(),owner.ownerCreated(),owner.ownerUpdated())) return null;
        // Include inactive towers in the timestamp check. A deactivation,
        // rename or creation during/after the date makes that day ambiguous.
        List<ScheduledTower> all = jdbc.query(SCHEDULED_TOWERS,p,(rs,i)->new ScheduledTower(
                rs.getLong("id"),rs.getString("tower"),rs.getBoolean("is_active"),
                dateTime(rs,"created_at"),dateTime(rs,"updated_at")));
        return prospectiveTowerSet(all,start);
    }

    static Map<Long,String> prospectiveTowerSet(List<ScheduledTower> all, LocalDateTime start) {
        if (all.isEmpty() || all.size()>MAX_TOWERS || all.stream().anyMatch(
                t -> !unchanged(start,t.created(),t.updated()))) return null;
        return towerLabels(all.stream().filter(ScheduledTower::active).map(t->new Tower(t.id(),t.label())).toList());
    }

    static boolean unchanged(LocalDateTime start, LocalDateTime... dates) {
        return Arrays.stream(dates).allMatch(d -> d != null && !d.isAfter(start));
    }

    static Map<Long,String> towerLabels(List<Tower> towers) {
        if (towers.isEmpty() || towers.size()>MAX_TOWERS) return null;
        Map<Long,String> labels = new LinkedHashMap<>();
        Set<String> names = new HashSet<>();
        for (Tower t : towers) if (t.id()<=0 || t.label()==null || t.label().isBlank()
                || labels.putIfAbsent(t.id(),t.label())!=null || !names.add(t.label())) return null;
        return labels;
    }

    /** Accept only a complete, identical previous batch with the same verified owner. */
    Map<Long,String> priorLabels(List<ScheduledRow> rows, ScheduledOwner owner, LocalDate date) {
        if (rows.isEmpty() || rows.size()>MAX_EMPLOYEES) return null;
        String batch = null;
        Map<Long,String> confirmed = null;
        Set<String> identities = new HashSet<>();
        for (ScheduledRow row : rows) {
            if (row.payload()==null || row.employeeId()==null || row.employeeId().isBlank()
                    || !identities.add(row.employeeId())) return null;
            try {
                JsonNode n = json.readTree(row.payload());
                if (!matches(n,"version",VERSION) || !matches(n,"tenantId",owner.tenantId())
                        || !matches(n,"companyId",owner.owner().companyId()) || !matches(n,"branchId",owner.owner().branchId())
                        || !matches(n,"locationId",owner.owner().id()) || !matches(n,"employeeCount",rows.size())
                        || !date.toString().equals(n.path("date").asText())
                        || !n.path("batch").isTextual() || n.path("batch").asText().isBlank()) return null;
                if (batch == null) batch=n.path("batch").asText();
                else if (!batch.equals(n.path("batch").asText())) return null;
                JsonNode labels=n.path("towerLabels"),counts=n.path("towerCounts");
                if (!labels.isObject() || !counts.isObject() || labels.size()==0 || labels.size()>MAX_TOWERS
                        || labels.size()!=counts.size()) return null;
                List<Tower> towers = new ArrayList<>();
                var fields=labels.fields();
                while(fields.hasNext()) {
                    var entry=fields.next();
                    if (!entry.getValue().isTextual() || !counts.path(entry.getKey()).isIntegralNumber()
                            || !counts.path(entry.getKey()).canConvertToLong() || counts.path(entry.getKey()).longValue()<0) return null;
                    towers.add(new Tower(Long.parseLong(entry.getKey()),entry.getValue().asText()));
                }
                Map<Long,String> mapped=towerLabels(towers);
                if (mapped==null) return null;
                if (confirmed==null) confirmed=mapped;
                else if (!confirmed.equals(mapped)) return null;
            } catch (Exception ex) { return null; }
        }
        return confirmed;
    }

    private static boolean matches(JsonNode node,String field,long value) {
        JsonNode n=node.path(field);
        return n.isIntegralNumber() && n.canConvertToLong() && n.longValue()==value;
    }

    private static CustomMessageException conflict(String message) {
        return new CustomMessageException(HttpStatus.CONFLICT, "REPORT-DYNAMIC-409", message);
    }
}
