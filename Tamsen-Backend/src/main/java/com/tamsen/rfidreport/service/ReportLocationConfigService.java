package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.exception.CustomMessageException;
import com.tamsen.rfidreport.model.AuditLog;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import static com.tamsen.rfidreport.service.ReportLocationScopeService.*;

@Service
public class ReportLocationConfigService {
    private static final Logger LOG = LoggerFactory.getLogger(ReportLocationConfigService.class);
    public record Status(long tenantId, String clientCode, boolean schemaReady, boolean writesEnabled) {}
    public record LocationRow(long id, String location, String status, boolean masterActive, boolean configActive,
                              Long companyId, String companyName, Long branchId, String branchName,
                              LocalDate verifiedFrom, long activeTowerCount) {}
    public record TowerRow(long id, String tower, boolean active) {}
    public record SourceRow(String location) {}
    public record CreateMapping(Long companyId, Long branchId, String location, LocalDate verifiedFrom,
                                Boolean confirmed, List<String> towers) {}
    public record SetActive(Boolean active) {}
    public record AddTower(String tower) {}

    private record Master(long id, String clientCode, String location, boolean active) {}
    private record Owned(long id, String clientCode, String location, boolean configActive) {}

    // The extra left joins allow administrators to see unmapped or inconsistent
    // master rows without returning foreign ownership metadata.
    private static final String LIST_JOINS = """
            FROM client_location_master m
            LEFT JOIN report_location_ownership o ON o.location_master_id = m.id
            LEFT JOIN companies c ON c.id = o.company_id AND c.tenant_id = :tenantId
                AND c.status = 'ACTIVE' AND c.deleted_at IS NULL
            LEFT JOIN branches b ON b.id = o.branch_id AND b.tenant_id = :tenantId
                AND b.company_id = c.id AND b.status = 'ACTIVE' AND b.deleted_at IS NULL
            """;
    private static final String OWNERSHIP_VALID = """
            o.tenant_id = :tenantId AND BINARY o.source_client_code = BINARY m.client_code
            AND BINARY o.source_location = BINARY m.location AND c.id IS NOT NULL AND b.id IS NOT NULL
            """;
    private static final String MASTER_FILTER = """
            WHERE m.client_code = :clientCode AND BINARY m.client_code = BINARY :clientCode
              AND m.location LIKE :pattern ESCAPE '!'
            """;

    private final NamedParameterJdbcTemplate jdbc;
    private final ReportLocationScopeService scopes;
    private final CacheManager caches;
    private final AuditService audit;
    private final boolean writesEnabled;

    public ReportLocationConfigService(NamedParameterJdbcTemplate jdbc, ReportLocationScopeService scopes,
                                       CacheManager caches, AuditService audit,
                                       @Value("${report.location-config.writes-enabled:false}") boolean writesEnabled) {
        this.jdbc = jdbc;
        this.scopes = scopes;
        this.caches = caches;
        this.audit = audit;
        this.writesEnabled = writesEnabled;
    }

    @Transactional(readOnly = true)
    public Status status(long tenantId) {
        Scope scope = scopes.configurationScope(tenantId, "view");
        boolean ready = scopes.schemaReady();
        return new Status(scope.tenantId(), scope.clientCode(), ready, ready && writesEnabled);
    }

    @Transactional(readOnly = true)
    public Page<Choice> companies(long tenantId, String q, int page, int size) {
        Scope scope = scopes.configurationScope(tenantId, "view");
        var p = searchParams(scope, q, page, size);
        String where = """
                FROM companies c WHERE c.tenant_id = :tenantId
                 AND c.status = 'ACTIVE' AND c.deleted_at IS NULL
                 AND c.company_name LIKE :pattern ESCAPE '!'
                """;
        return new Page<>(jdbc.query("SELECT c.id, c.company_name " + where
                + " ORDER BY c.company_name,c.id LIMIT :limit OFFSET :offset", p,
                (rs, i) -> new Choice(rs.getLong(1), rs.getString(2))),
                count(where, p), page, size);
    }

    @Transactional(readOnly = true)
    public Page<Choice> branches(long tenantId, long companyId, String q, int page, int size) {
        Scope scope = scopes.configurationScope(tenantId, "view");
        scopes.resolve(tenantId, companyId, null, "view");
        var p = searchParams(scope, q, page, size).addValue("selectedCompany", companyId);
        String where = """
                FROM branches b JOIN companies c ON c.id = b.company_id AND c.tenant_id = b.tenant_id
                WHERE b.tenant_id = :tenantId AND c.id = :selectedCompany
                  AND c.status = 'ACTIVE' AND c.deleted_at IS NULL
                  AND b.status = 'ACTIVE' AND b.deleted_at IS NULL
                  AND b.branch_name LIKE :pattern ESCAPE '!'
                """;
        return new Page<>(jdbc.query("SELECT b.id,b.branch_name " + where
                + " ORDER BY b.branch_name,b.id LIMIT :limit OFFSET :offset", p,
                (rs, i) -> new Choice(rs.getLong(1), rs.getString(2))),
                count(where, p), page, size);
    }

    @Transactional(readOnly = true)
    public Page<LocationRow> list(long tenantId, String q, int page, int size) {
        Scope scope = scopes.configurationScope(tenantId, "view");
        scopes.requireSchema();
        var p = searchParams(scope, q, page, size);
        String sql = """
                SELECT m.id, m.location, m.is_active,
                       o.location_master_id AS owner_id, o.config_active,
                       CASE WHEN (%s) THEN 1 ELSE 0 END AS valid_owner,
                       c.id AS company_id, c.company_name, b.id AS branch_id, b.branch_name, o.verified_from,
                       (SELECT COUNT(*) FROM client_location_tower_master t
                         WHERE t.client_code = m.client_code AND t.location = m.location
                           AND BINARY t.client_code = BINARY m.client_code
                           AND BINARY t.location = BINARY m.location AND t.is_active = 1) AS tower_count
                """.formatted(OWNERSHIP_VALID) + LIST_JOINS + MASTER_FILTER
                + " ORDER BY m.location,m.id LIMIT :limit OFFSET :offset";
        List<LocationRow> rows = jdbc.query(sql, p, (rs, i) -> {
            boolean valid = rs.getBoolean("valid_owner");
            boolean mapped = rs.getObject("owner_id") != null;
            boolean masterActive = rs.getBoolean("is_active");
            String state = !mapped ? "UNMAPPED" : !valid ? "CONFLICT"
                    : rs.getBoolean("config_active") && masterActive ? "ACTIVE" : "INACTIVE";
            return new LocationRow(rs.getLong("id"), rs.getString("location"), state, masterActive,
                    valid && rs.getBoolean("config_active"),
                    valid ? rs.getLong("company_id") : null, valid ? rs.getString("company_name") : null,
                    valid ? rs.getLong("branch_id") : null, valid ? rs.getString("branch_name") : null,
                    valid ? rs.getObject("verified_from", LocalDate.class) : null, rs.getLong("tower_count"));
        });
        return new Page<>(rows, count(" FROM client_location_master m " + MASTER_FILTER, p), page, size);
    }

    /** Discover exact raw source labels missing from the location master. No employee details. */
    @Transactional(readOnly = true)
    public Page<SourceRow> sources(long tenantId, LocalDate from, LocalDate to, String q, int page, int size) {
        Scope scope = scopes.configurationScope(tenantId, "view");
        validateBusinessDate(from);
        validateBusinessDate(to);
        if (from.isAfter(to) || ChronoUnit.DAYS.between(from, to) > 30) {
            throw invalid("Source discovery supports at most 31 inclusive business days.");
        }
        var p = searchParams(scope, q, page, size)
                .addValue("from", from).addValue("until", to.plusDays(1));
        String group = """
                FROM main s
                WHERE s.client_code = :clientCode AND BINARY s.client_code = BINARY :clientCode
                  AND s.date >= :from AND s.date < :until
                  AND s.location IS NOT NULL AND TRIM(s.location) <> ''
                  AND s.location LIKE :pattern ESCAPE '!'
                  AND NOT EXISTS (
                    SELECT 1 FROM client_location_master m WHERE m.client_code = :clientCode
                      AND BINARY m.client_code = BINARY :clientCode
                      AND BINARY m.location = BINARY s.location
                  )
                GROUP BY BINARY s.location
                """;
        Long total = jdbc.queryForObject("SELECT COUNT(*) FROM (SELECT 1 " + group + ") keys_found", p, Long.class);
        List<SourceRow> rows = jdbc.query("SELECT MIN(s.location) AS source_location " + group
                + " ORDER BY source_location, BINARY source_location LIMIT :limit OFFSET :offset",
                p, (rs, i) -> new SourceRow(rs.getString(1)));
        return new Page<>(rows, total == null ? 0 : total, page, size);
    }

    @Transactional(readOnly = true)
    public Page<TowerRow> towers(long tenantId, long locationId, int page, int size) {
        Scope scope = scopes.configurationScope(tenantId, "view");
        scopes.requireSchema();
        var p = pageParams(scope.params().addValue("locationId", locationId), page, size);
        if (count(" FROM client_location_master m WHERE m.id = :locationId "
                + "AND BINARY m.client_code = BINARY :clientCode", p) != 1) throw notFound();
        // Even unmapped locations can be inspected by their own configuration admin.
        String where = """
                FROM client_location_tower_master t JOIN client_location_master m
                  ON t.client_code = m.client_code AND t.location = m.location
                  AND BINARY t.client_code = BINARY m.client_code AND BINARY t.location = BINARY m.location
                WHERE m.id = :locationId AND BINARY m.client_code = BINARY :clientCode
                """;
        List<TowerRow> rows = jdbc.query("SELECT t.id,t.tower,t.is_active " + where
                + " ORDER BY t.tower,t.id LIMIT :limit OFFSET :offset", p,
                (rs, i) -> new TowerRow(rs.getLong(1), rs.getString(2), rs.getBoolean(3)));
        return new Page<>(rows, count(where, p), page, size);
    }

    @Transactional
    public long create(long tenantId, CreateMapping input) {
        Scope scope = requireWrite(tenantId, "create");
        if (input == null || input.companyId() == null || input.branchId() == null
                || input.companyId() <= 0 || input.branchId() <= 0 || !Boolean.TRUE.equals(input.confirmed())) {
            throw invalid("Select company and branch and confirm the historical ownership.");
        }
        validateBusinessDate(input.verifiedFrom());
        String location = sourceLabel(input.location(), 100, "Location");
        List<String> towers = input.towers() == null ? List.of() : input.towers();
        if (towers.size() > 100) throw invalid("At most 100 initial towers can be added.");
        HashSet<String> seen = new HashSet<>();
        for (String tower : towers) {
            String valid = sourceLabel(tower, 10, "Tower");
            if (!seen.add(valid.toLowerCase(Locale.ROOT))) throw invalid("Duplicate tower name.");
        }
        var p = scope.params().addValue("selectedCompany", input.companyId())
                .addValue("selectedBranch", input.branchId()).addValue("location", location);
        // Lock live parent rows before linking source identity. Parent changes and
        // concurrent config writes cannot race past these checks in this transaction.
        List<Long> parents = jdbc.query("""
                SELECT b.id FROM tenants n JOIN companies c ON c.tenant_id = n.id
                JOIN branches b ON b.tenant_id = n.id AND b.company_id = c.id
                WHERE n.id = :tenantId AND BINARY n.client_code = BINARY :clientCode
                  AND c.id = :selectedCompany AND b.id = :selectedBranch
                  AND n.status = 'ACTIVE' AND n.deleted_at IS NULL
                  AND c.status = 'ACTIVE' AND c.deleted_at IS NULL
                  AND b.status = 'ACTIVE' AND b.deleted_at IS NULL FOR UPDATE
                """, p, (rs, i) -> rs.getLong(1));
        if (parents.size() != 1) throw denied("Company and branch must be active under the selected tenant.");

        try {
            Master master = masterByLabel(p);
            if (master == null) {
                jdbc.update("""
                        INSERT INTO client_location_master (client_code,location,is_active,created_at,updated_at)
                        VALUES (:clientCode,:location,1,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)
                        """, p);
                master = masterByLabel(p);
            }
            if (master == null || !master.clientCode().equals(scope.clientCode()) || !master.location().equals(location)) {
                throw conflict("Source label conflicts with an existing location. Use the exact existing label; do not rename it.");
            }
            if (!master.active()) throw conflict("The existing location master is inactive; review it before mapping.");
            p.addValue("id", master.id()).addValue("verifiedFrom", input.verifiedFrom());
            if (count("""
                    FROM report_location_ownership
                    WHERE location_master_id = :id OR
                          (source_client_code = :clientCode AND source_location = :location)
                    """, p) != 0) throw conflict("Location already has a verified owner. Ownership cannot be reassigned.");
            jdbc.update("""
                    INSERT INTO report_location_ownership
                        (location_master_id,tenant_id,company_id,branch_id,source_client_code,source_location,
                         verified_from,config_active,verified_by,updated_by)
                    VALUES (:id,:tenantId,:selectedCompany,:selectedBranch,:clientCode,:location,
                            :verifiedFrom,1,:actorId,:actorId)
                    """, p);
            for (String tower : towers) insertTower(scope, location, tower);
            long id = master.id();
            afterCommit(scope, id, location, AuditLog.Action.CREATE,
                    null, Map.of("locationId", id, "companyId", input.companyId(), "branchId", input.branchId(),
                            "verifiedFrom", input.verifiedFrom().toString()), "RFID location ownership created");
            return id;
        } catch (DuplicateKeyException ex) {
            throw conflict("Source ownership or tower already exists. Refresh and review the existing configuration.");
        }
    }

    @Transactional
    public void setActive(long tenantId, long locationId, SetActive input) {
        Scope scope = requireWrite(tenantId, "edit");
        boolean active = requiredActive(input);
        Owned row = ownedForUpdate(scope, locationId);
        if (row.configActive() == active) return;
        // Never delete ownership/history or mutate the source master on deactivation.
        if (active) {
            var p = scope.params().addValue("id", locationId);
            Long count = jdbc.queryForObject("""
                    SELECT COUNT(*) FROM client_location_master
                    WHERE id = :id AND BINARY client_code = BINARY :clientCode AND is_active = 1
                    """, p, Long.class);
            if (!Objects.equals(count, 1L)) throw conflict("The source location master is inactive.");
        }
        jdbc.update("""
                UPDATE report_location_ownership SET config_active = :active, updated_by = :actorId,
                    updated_at = CURRENT_TIMESTAMP(6)
                WHERE location_master_id = :id AND tenant_id = :tenantId
                  AND BINARY source_client_code = BINARY :clientCode
                """, scope.params().addValue("id", locationId).addValue("active", active));
        afterCommit(scope, locationId, row.location(), AuditLog.Action.UPDATE,
                Map.of("active", row.configActive()), Map.of("active", active), "RFID configuration status changed");
    }

    @Transactional
    public void addTower(long tenantId, long locationId, AddTower input) {
        Scope scope = requireWrite(tenantId, "edit");
        String tower = sourceLabel(input == null ? null : input.tower(), 10, "Tower");
        Owned row = ownedForUpdate(scope, locationId);
        try {
            insertTower(scope, row.location(), tower);
            touch(scope, locationId);
            afterCommit(scope, locationId, row.location(), AuditLog.Action.UPDATE,
                    null, Map.of("towerAdded", tower), "RFID tower added");
        } catch (DuplicateKeyException ex) {
            throw conflict("Tower already exists. Use the existing tower status control to reactivate it.");
        }
    }

    @Transactional
    public void setTowerActive(long tenantId, long locationId, long towerId, SetActive input) {
        Scope scope = requireWrite(tenantId, "edit");
        boolean active = requiredActive(input);
        Owned row = ownedForUpdate(scope, locationId);
        var p = scope.params().addValue("location", row.location()).addValue("towerId", towerId)
                .addValue("active", active);
        List<TowerRow> existing = jdbc.query("""
                SELECT id,tower,is_active FROM client_location_tower_master
                WHERE id = :towerId AND BINARY client_code = BINARY :clientCode
                  AND BINARY location = BINARY :location FOR UPDATE
                """, p, (rs, i) -> new TowerRow(rs.getLong(1), rs.getString(2), rs.getBoolean(3)));
        if (existing.size() != 1) throw notFound();
        if (existing.get(0).active() == active) return;
        jdbc.update("""
                UPDATE client_location_tower_master SET is_active = :active, updated_at = CURRENT_TIMESTAMP
                WHERE id = :towerId AND BINARY client_code = BINARY :clientCode
                  AND BINARY location = BINARY :location
                """, p);
        touch(scope, locationId);
        afterCommit(scope, locationId, row.location(), AuditLog.Action.UPDATE,
                Map.of("towerId", towerId, "active", existing.get(0).active()),
                Map.of("towerId", towerId, "active", active), "RFID tower status changed");
    }

    private Scope requireWrite(long tenantId, String action) {
        Scope scope = scopes.configurationScope(tenantId, action);
        scopes.requireSchema();
        if (!writesEnabled) {
            throw new CustomMessageException(HttpStatus.SERVICE_UNAVAILABLE, "REPORT-CONFIG-LOCKED",
                    "Configuration writes are locked pending isolated migration and report-scope verification.");
        }
        return scope;
    }

    private Master masterByLabel(MapSqlParameterSource p) {
        List<Master> values = jdbc.query("""
                SELECT id,client_code,location,is_active FROM client_location_master
                WHERE client_code = :clientCode AND location = :location FOR UPDATE
                """, p, (rs, i) -> new Master(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getBoolean(4)));
        if (values.size() > 1) throw conflict("Source identity is ambiguous.");
        return values.isEmpty() ? null : values.get(0);
    }

    private Owned ownedForUpdate(Scope scope, long locationId) {
        List<Owned> rows = jdbc.query("SELECT m.id,m.client_code,m.location,o.config_active "
                + VALID_OWNERSHIP + SCOPE_PREDICATE + " AND m.id = :id FOR UPDATE",
                scope.params().addValue("id", locationId),
                (rs, i) -> new Owned(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getBoolean(4)));
        if (rows.size() != 1) throw notFound();
        return rows.get(0);
    }

    private void insertTower(Scope scope, String location, String tower) {
        jdbc.update("""
                INSERT INTO client_location_tower_master
                    (client_code,location,tower,is_active,created_at,updated_at)
                VALUES (:clientCode,:location,:tower,1,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)
                """, scope.params().addValue("location", location).addValue("tower", tower));
    }

    private void touch(Scope scope, long locationId) {
        jdbc.update("""
                UPDATE report_location_ownership SET updated_by = :actorId,updated_at = CURRENT_TIMESTAMP(6)
                WHERE location_master_id = :id AND tenant_id = :tenantId
                  AND BINARY source_client_code = BINARY :clientCode
                """, scope.params().addValue("id", locationId));
    }

    // Use exact immutable labels. Do not trim a raw source into a different identity.
    // The supplied raw tower column is VARCHAR(10), though the existing master allows 20.
    static String sourceLabel(String label, int max, String field) {
        if (label == null || label.isBlank() || !label.equals(label.strip())
                || label.codePointCount(0, label.length()) > max
                || label.codePoints().anyMatch(cp -> cp > 0xFFFF || Character.isISOControl(cp))
                || "ALL".equalsIgnoreCase(label)) {
            throw invalid(field + " must be a nonblank exact source label, 1-" + max
                    + " source-compatible characters, without surrounding whitespace, control characters or reserved All.");
        }
        return label;
    }

    private static boolean requiredActive(SetActive input) {
        if (input == null || input.active() == null) throw invalid("Active status is required.");
        return input.active();
    }

    static String prefixPattern(String q) {
        String term = q == null ? "" : q.strip();
        if (term.length() > 100) throw invalid("Search is limited to 100 characters.");
        return term.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
    }

    private static MapSqlParameterSource searchParams(Scope scope, String q, int page, int size) {
        return pageParams(scope.params().addValue("pattern", prefixPattern(q)), page, size);
    }

    private long count(String fromWhere, MapSqlParameterSource p) {
        Long total = jdbc.queryForObject("SELECT COUNT(*) " + fromWhere, p, Long.class);
        return total == null ? 0 : total;
    }

    private static CustomMessageException conflict(String message) {
        return new CustomMessageException(HttpStatus.CONFLICT, "REPORT-CONFIG-409", message);
    }

    private static CustomMessageException notFound() {
        return new CustomMessageException(HttpStatus.NOT_FOUND, "REPORT-CONFIG-404",
                "Location or tower is unavailable in this tenant's verified configuration.");
    }

    private void afterCommit(Scope scope, long id, String location, AuditLog.Action action,
                             Object oldValue, Object newValue, String notes) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    Cache locations = caches.getCache("locations");
                    if (locations != null) locations.evict(scope.clientCode());
                    Cache towers = caches.getCache("towers");
                    if (towers != null) {
                        // Known existing cache keys are clientCode:location; remove
                        // only keys for this client, including All variants.
                        Object nativeCache = towers.getNativeCache();
                        if (nativeCache instanceof com.github.benmanes.caffeine.cache.Cache<?, ?> caffeine) {
                            caffeine.asMap().keySet().removeIf(key -> key instanceof String s
                                    && s.startsWith(scope.clientCode() + ":"));
                        } else {
                            towers.evict(scope.clientCode() + ":" + location);
                            towers.evict(scope.clientCode() + ":All");
                        }
                    }
                } catch (RuntimeException ex) {
                    LOG.warn("RFID master cache invalidation failed for tenant {}, location id {}",
                            scope.tenantId(), id);
                }
                try {
                    // Explicit actor/tenant survive the existing async audit executor.
                    audit.log(action, "REPORT_LOCATION_OWNERSHIP", id, oldValue, newValue, notes,
                            scope.tenantId(), scope.actorId());
                } catch (RuntimeException ex) {
                    LOG.warn("RFID post-commit audit dispatch failed for tenant {}, location id {}",
                            scope.tenantId(), id);
                }
            }
        });
    }
}
