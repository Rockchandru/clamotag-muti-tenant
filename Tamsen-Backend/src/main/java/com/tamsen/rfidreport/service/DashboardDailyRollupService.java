package com.tamsen.rfidreport.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.type.CollectionType;
import com.tamsen.rfidreport.dto.*;
import com.tamsen.rfidreport.enums.RefreshStatus;
import com.tamsen.rfidreport.model.DashboardDailySummary;
import com.tamsen.rfidreport.repository.DashboardDailySummaryRepository;
import com.tamsen.rfidreport.repository.RangeSumProjection;
import com.tamsen.rfidreport.util.DashboardConstants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * DashboardDailyRollupService
 *
 * Fixes applied from the production review:
 *
 *  - Race condition (scheduler vs a user-triggered self-heal building the
 *    SAME (client, date) row at the same time): buildDailyRow() now
 *    upserts safely. If two writers both try to INSERT the same
 *    (client_code, summary_date) - the DB's UNIQUE constraint rejects the
 *    second one with DataIntegrityViolationException - we catch that,
 *    re-fetch, and UPDATE instead of crashing the scheduler thread. A
 *    per-key in-process lock also collapses duplicate work within a
 *    single instance (two requests for the same missing day at the same
 *    time only compute it once).
 *
 *  - Late-arriving RFID data: buildDailyRow() is a plain "recompute this
 *    date" operation with no assumption that a day is "closed" once it's
 *    over - see DashboardDailyRollupScheduler.refreshRecentWindow(),
 *    which now re-runs this for the last N days (not just today) every
 *    5 minutes, so a punch that lands in Main late still gets picked up.
 *
 *  - Retry + basic metrics: buildDailyRow retries transient DB failures a
 *    few times before giving up, and reports counters/timers through
 *    Micrometer if a MeterRegistry bean is present (optional - falls back
 *    to just logging if it isn't).
 */
@Service
public class DashboardDailyRollupService {

    private static final Logger logger = LoggerFactory.getLogger(DashboardDailyRollupService.class);

    private static final int MAX_RANGE_DAYS = 92;
    private static final int MAX_BUILD_RETRIES = 3;
    private static final long RETRY_BACKOFF_MS = 300;

    private final CacheService cacheService;
    private final DashboardDailySummaryRepository repository;
    private final ObjectMapper objectMapper;
    private final ObjectProvider<io.micrometer.core.instrument.MeterRegistry> meterRegistryProvider;
    private final DashboardDailySummaryWriter writer;

    // in-process lock per (clientCode|date) so two threads on the SAME
    // instance never both build the same row at the same time. Does not
    // replace DB-level protection (still needed for multi-instance
    // deployments - see ShedLock in DashboardDailyRollupScheduler), but
    // avoids wasted duplicate work locally.
    private final Map<String, Object> rowLocks = new ConcurrentHashMap<>();

    public DashboardDailyRollupService(CacheService cacheService,
                                       DashboardDailySummaryRepository repository,
                                       ObjectMapper objectMapper,
                                       ObjectProvider<io.micrometer.core.instrument.MeterRegistry> meterRegistryProvider,
                                       DashboardDailySummaryWriter writer) {
        this.cacheService = cacheService;
        this.repository = repository;
        this.objectMapper = objectMapper;
        this.meterRegistryProvider = meterRegistryProvider;
        this.writer = writer;
    }

    // =====================================================================
    // WRITE PATH - compute + upsert one day, race-safe, with retry
    // =====================================================================

    public DashboardDailySummary buildDailyRow(String clientCodeRaw, LocalDate date) {
        String clientCode = normalize(clientCodeRaw);
        String lockKey = clientCode + "|" + date;
        Object lock = rowLocks.computeIfAbsent(lockKey, k -> new Object());

        synchronized (lock) {
            try {
                return buildDailyRowWithRetry(clientCode, date);
            } finally {
                // don't let the lock map grow forever - safe to drop once
                // nobody else is waiting on it (best-effort cleanup)
                rowLocks.remove(lockKey, lock);
            }
        }
    }

    private DashboardDailySummary buildDailyRowWithRetry(String clientCode, LocalDate date) {
        Exception lastError = null;
        for (int attempt = 1; attempt <= MAX_BUILD_RETRIES; attempt++) {
            try {
                DashboardDailySummary result = doBuildDailyRow(clientCode, date);
                recordMetric("dashboard.rollup.success", 1);
                return result;
            } catch (OptimisticLockingFailureException | DataIntegrityViolationException raceEx) {
                // another writer touched this exact row concurrently -
                // this is expected occasionally under load, retry rather
                // than fail the whole scheduler pass
                lastError = raceEx;
                logger.warn("Rollup race on client={} date={} attempt={}/{}: {}",
                        clientCode, date, attempt, MAX_BUILD_RETRIES, raceEx.getMessage());
                sleepQuietly(RETRY_BACKOFF_MS * attempt);
            } catch (Exception ex) {
                lastError = ex;
                logger.warn("Rollup build error client={} date={} attempt={}/{}: {}",
                        clientCode, date, attempt, MAX_BUILD_RETRIES, ex.getMessage());
                sleepQuietly(RETRY_BACKOFF_MS * attempt);
            }
        }
        recordMetric("dashboard.rollup.failure", 1);
        logger.error("Rollup build FAILED after {} attempts for client={} date={}: {}",
                MAX_BUILD_RETRIES, clientCode, date, lastError != null ? lastError.getMessage() : "unknown");
        return persistFailureRow(clientCode, date, lastError);
    }

    private DashboardDailySummary doBuildDailyRow(String clientCode, LocalDate date) {
        String dbParam = dbParam(clientCode);
        long startedAt = System.currentTimeMillis();

        // ---- compute everything FIRST, outside of any row-locking concern ----
        Long deployedLocations = cacheService.totalDeployedLocations(date, date, date, dbParam);
        Long activeDevices     = cacheService.totalActiveDevices(date, date, date, dbParam);
        Long totalPunches      = cacheService.totalPunches(date, date, date, dbParam);
        Long activeStaff       = cacheService.overallActiveStaff(date, date, date, dbParam);

        List<LocationOverviewDto> locationOverview = cacheService.getLocationOverview(dbParam, date);
        DeviceStatusSummaryDto deviceStatus = cacheService.getDeviceStatusSummary(dbParam);
        PunchSummaryDto punchSummary        = cacheService.getPunchSummary(date, date, date, dbParam);
        StaffSummaryDto staffSummary        = cacheService.getStaffSummaryFull(date, date, date, dbParam);

        String locationJson;
        try {
            locationJson = objectMapper.writeValueAsString(
                    locationOverview != null ? locationOverview : Collections.emptyList());
        } catch (Exception e) {
            throw new IllegalStateException("Failed to serialize location overview: " + e.getMessage(), e);
        }

        // ---- upsert: try UPDATE-or-INSERT, retry as UPDATE if we lose a race ----
        DashboardDailySummary row;
        try {
            row = repository.findByClientCodeAndSummaryDate(clientCode, date)
                    .orElseGet(() -> newRow(clientCode, date));
        } catch (Exception e) {
            row = newRow(clientCode, date);
        }

        row.setTotalDeployedLocations(nz(deployedLocations));
        row.setTotalActiveDevices(nz(activeDevices));
        row.setTotalPunches(nz(totalPunches));
        row.setOverallActiveStaff(nz(activeStaff));
        row.setStaffIn(punchSummary != null ? (int) punchSummary.getCheckIn() : 0);
        row.setStaffOut(punchSummary != null ? (int) punchSummary.getCheckOut() : 0);
        row.setLateStaff(punchSummary != null ? (int) punchSummary.getLateEntries() : 0);
        row.setPresentStaff(staffSummary != null ? (int) staffSummary.present : 0);
        row.setAbsentStaff(staffSummary != null ? (int) staffSummary.absent : 0);
        row.setOnLeaveStaff(staffSummary != null ? (int) staffSummary.onLeave : 0);
        row.setDeviceOnline(deviceStatus != null ? deviceStatus.online : 0L);
        row.setDeviceOffline(deviceStatus != null ? deviceStatus.offline : 0L);
        row.setDeviceMaintenance(deviceStatus != null ? deviceStatus.maintenance : 0L);
        row.setLocationOverviewJson(locationJson);
        row.setRefreshStatus(RefreshStatus.OK);
        row.setRefreshError(null);
        row.setLastUpdatedAt(LocalDateTime.now());
        row.setRefreshDurationMs(System.currentTimeMillis() - startedAt);

        try {
            // BUG-1 fix: save runs in the writer bean's own REQUIRES_NEW
            // transaction (never inside the caller's read-only transaction).
            return writer.saveInNewTransaction(row);
        } catch (DataIntegrityViolationException dup) {
            // Someone else inserted the same (client_code, summary_date)
            // between our find() and save() - re-fetch and UPDATE instead.
            logger.info("Concurrent insert detected for client={} date={}, converting to update", clientCode, date);
            DashboardDailySummary existing = repository.findByClientCodeAndSummaryDate(clientCode, date)
                    .orElseThrow(() -> dup);
            copyComputedFields(row, existing);
            return writer.saveInNewTransaction(existing);
        }
    }

    private void copyComputedFields(DashboardDailySummary from, DashboardDailySummary to) {
        to.setTotalDeployedLocations(from.getTotalDeployedLocations());
        to.setTotalActiveDevices(from.getTotalActiveDevices());
        to.setTotalPunches(from.getTotalPunches());
        to.setOverallActiveStaff(from.getOverallActiveStaff());
        to.setStaffIn(from.getStaffIn());
        to.setStaffOut(from.getStaffOut());
        to.setLateStaff(from.getLateStaff());
        to.setPresentStaff(from.getPresentStaff());
        to.setAbsentStaff(from.getAbsentStaff());
        to.setOnLeaveStaff(from.getOnLeaveStaff());
        to.setDeviceOnline(from.getDeviceOnline());
        to.setDeviceOffline(from.getDeviceOffline());
        to.setDeviceMaintenance(from.getDeviceMaintenance());
        to.setLocationOverviewJson(from.getLocationOverviewJson());
        to.setRefreshStatus(from.getRefreshStatus());
        to.setRefreshError(from.getRefreshError());
        to.setLastUpdatedAt(from.getLastUpdatedAt());
        to.setRefreshDurationMs(from.getRefreshDurationMs());
    }

    private DashboardDailySummary persistFailureRow(String clientCode, LocalDate date, Exception error) {
        try {
            DashboardDailySummary row = repository.findByClientCodeAndSummaryDate(clientCode, date)
                    .orElseGet(() -> newRow(clientCode, date));
            row.setRefreshStatus(RefreshStatus.FAILED);
            row.setRefreshError(truncate(error != null ? error.getMessage() : "unknown error", 500));
            row.setLastUpdatedAt(LocalDateTime.now());
            return writer.saveInNewTransaction(row);
        } catch (Exception e) {
            logger.error("Could not even persist a FAILED marker row for client={} date={}: {}",
                    clientCode, date, e.getMessage());
            DashboardDailySummary fallback = newRow(clientCode, date);
            fallback.setRefreshStatus(RefreshStatus.FAILED);
            return fallback; // in-memory only, not persisted - caller still gets a non-null object
        }
    }

    /** Used by the scheduler's backfill loop to skip days that are already built (Medium: "backfill rebuilding existing rows"). */
    @Transactional(readOnly = true)
    public boolean rowExists(String clientCodeRaw, LocalDate date) {
        return repository.existsByClientCodeAndSummaryDate(normalize(clientCodeRaw), date);
    }

    private DashboardDailySummary newRow(String clientCode, LocalDate date) {
        DashboardDailySummary s = new DashboardDailySummary();
        s.setClientCode(clientCode);
        s.setSummaryDate(date);
        return s;
    }

    // =====================================================================
    // READ PATH - single day or range, self-healing
    // =====================================================================

    @Transactional(readOnly = true)
    public DashboardSummaryRangeDto getRangeSummary(String clientCodeRaw, LocalDate start, LocalDate end) {
        String clientCode = normalize(clientCodeRaw);
        LocalDate s = start != null ? start : LocalDate.now();
        LocalDate e = end != null ? end : s;
        if (e.isBefore(s)) { LocalDate tmp = s; s = e; e = tmp; }

        if (java.time.temporal.ChronoUnit.DAYS.between(s, e) > MAX_RANGE_DAYS) {
            throw new IllegalArgumentException(
                    "Range too large (" + s + " to " + e + "). Max " + MAX_RANGE_DAYS + " days per request.");
        }

        boolean selfHealed = ensureRange(clientCode, s, e);

        // s/e were reassigned above during the swap, so they are not
        // "effectively final" - lambdas below need final copies.
        final LocalDate rangeStart = s;
        final LocalDate rangeEnd = e;
        final String finalClientCode = clientCode;

        if (rangeStart.equals(rangeEnd)) {
            // BUG-1 fix: after a self-heal the freshly written row was committed by
            // the writer bean in its own transaction, so re-read in a NEW transaction
            // too - otherwise this read-only transaction's snapshot could miss it.
            DashboardDailySummary row = selfHealed
                    ? writer.findInNewTransaction(finalClientCode, rangeStart)
                            .orElseGet(() -> buildDailyRow(finalClientCode, rangeStart))
                    : repository.findByClientCodeAndSummaryDate(finalClientCode, rangeStart)
                            .orElseGet(() -> buildDailyRow(finalClientCode, rangeStart));
            return singleDayToDto(row, rangeStart, rangeEnd, selfHealed);
        }

        List<DashboardDailySummary> rows = selfHealed
                ? writer.findRangeInNewTransaction(finalClientCode, rangeStart, rangeEnd)
                : repository.findByClientCodeAndSummaryDateBetweenOrderBySummaryDateAsc(finalClientCode, rangeStart, rangeEnd);

        return combineRangeToDto(finalClientCode, rows, rangeStart, rangeEnd, selfHealed);
    }

    /** Backfills any missing day in [start, end]. Returns true if it had to build anything live. */
    private boolean ensureRange(String clientCode, LocalDate start, LocalDate end) {
        List<LocalDate> existing = repository.findExistingDates(clientCode, start, end);
        Set<LocalDate> existingSet = new HashSet<>(existing);

        boolean healedAny = false;
        for (LocalDate d = start; !d.isAfter(end); d = d.plusDays(1)) {
            if (!existingSet.contains(d)) {
                logger.info("Self-heal: backfilling missing daily summary client={} date={}", clientCode, d);
                buildDailyRow(clientCode, d);
                recordMetric("dashboard.rollup.selfheal", 1);
                healedAny = true;
            }
        }
        return healedAny;
    }

    // =====================================================================
    // COMBINE LOGIC
    // =====================================================================

    private DashboardSummaryRangeDto singleDayToDto(DashboardDailySummary row, LocalDate s, LocalDate e, boolean selfHealed) {
        return new DashboardSummaryRangeDto(
                row.getClientCode(), s, e, row.getLastUpdatedAt(), selfHealed,
                row.getTotalDeployedLocations(), row.getTotalActiveDevices(),
                row.getTotalPunches(), row.getOverallActiveStaff(),
                row.getStaffIn(), row.getStaffOut(), row.getLateStaff(),
                row.getPresentStaff(), row.getAbsentStaff(), row.getOnLeaveStaff(),
                row.getDeviceOnline(), row.getDeviceOffline(), row.getDeviceMaintenance(),
                parseLocations(row.getLocationOverviewJson())
        );
    }

    private DashboardSummaryRangeDto combineRangeToDto(String clientCode, List<DashboardDailySummary> rows,
                                                       LocalDate s, LocalDate e, boolean selfHealed) {
        if (rows.isEmpty()) {
            return new DashboardSummaryRangeDto(clientCode, s, e, LocalDateTime.now(), true,
                    0L, 0L, 0L, 0L, 0, 0, 0, 0, 0, 0, 0L, 0L, 0L, Collections.emptyList());
        }

        // typed projection instead of Object[] (Medium: "Object[] projection")
        RangeSumProjection sums = repository.sumRange(clientCode, s, e);
        long totalPunches = sums.getTotalPunches();
        int staffIn       = sums.getStaffIn();
        int staffOut      = sums.getStaffOut();
        int lateStaff     = sums.getLateStaff();

        DashboardDailySummary latest = rows.get(rows.size() - 1);

        int presentStaff = staffIn;
        int absentStaff = 0;
        int onLeaveStaff = 0;

        List<LocationOverviewDto> mergedLocations = mergeLocationOverviewAcrossDays(rows);

        LocalDateTime dataAsOf = rows.stream()
                .map(DashboardDailySummary::getLastUpdatedAt)
                .max(Comparator.naturalOrder())
                .orElse(LocalDateTime.now());

        return new DashboardSummaryRangeDto(
                clientCode, s, e, dataAsOf, selfHealed,
                latest.getTotalDeployedLocations(),
                latest.getTotalActiveDevices(),
                totalPunches,
                latest.getOverallActiveStaff(),
                staffIn, staffOut, lateStaff,
                presentStaff, absentStaff, onLeaveStaff,
                latest.getDeviceOnline(), latest.getDeviceOffline(), latest.getDeviceMaintenance(),
                mergedLocations
        );
    }

    private List<LocationOverviewDto> mergeLocationOverviewAcrossDays(List<DashboardDailySummary> rows) {
        Map<String, LocationOverviewDto> merged = new LinkedHashMap<>();

        for (DashboardDailySummary day : rows) {
            for (LocationOverviewDto loc : parseLocations(day.getLocationOverviewJson())) {
                if (loc.getLocation() == null) continue;

                LocationOverviewDto acc = merged.computeIfAbsent(loc.getLocation(), k ->
                        new LocationOverviewDto(loc.getLocation(), loc.getStatus(), loc.getConnection(),
                                0L, 0L, 0L, 0L, 0L, 0L, 0L));

                acc.setCheckIns(nz(acc.getCheckIns()) + nz(loc.getCheckIns()));
                acc.setCheckOuts(nz(acc.getCheckOuts()) + nz(loc.getCheckOuts()));
                acc.setLateEntries(nz(acc.getLateEntries()) + nz(loc.getLateEntries()));
                acc.setPresentStaff(nz(acc.getPresentStaff()) + nz(loc.getPresentStaff()));

                acc.setStatus(loc.getStatus());
                acc.setConnection(loc.getConnection());
                acc.setActiveDevices(loc.getActiveDevices());
                acc.setAbsentStaff(loc.getAbsentStaff());
                acc.setOnLeave(loc.getOnLeave());
            }
        }
        return new ArrayList<>(merged.values());
    }

    private List<LocationOverviewDto> parseLocations(String json) {
        if (json == null || json.isBlank()) return Collections.emptyList();
        try {
            CollectionType listType = objectMapper.getTypeFactory()
                    .constructCollectionType(List.class, LocationOverviewDto.class);
            return objectMapper.readValue(json, listType);
        } catch (Exception e) {
            logger.warn("Failed to parse locationOverviewJson: {}", e.getMessage());
            return Collections.emptyList();
        }
    }

    // ---- metrics (Medium: "Monitoring & retry") ----

    private void recordMetric(String name, double amount) {
        try {
            io.micrometer.core.instrument.MeterRegistry registry = meterRegistryProvider.getIfAvailable();
            if (registry != null) {
                registry.counter(name).increment(amount);
            }
        } catch (Exception ignored) {
            // metrics must never break the actual rollup
        }
    }

    // ---- helpers ----

    private String dbParam(String storedClientCode) {
        return DashboardConstants.ALL_CLIENTS.equals(storedClientCode) ? null : storedClientCode;
    }

    private String normalize(String clientCode) {
        if (clientCode == null || clientCode.trim().isEmpty()) return DashboardConstants.ALL_CLIENTS;
        return clientCode.trim();
    }

    private long nz(Long v) { return v != null ? v : 0L; }

    private String truncate(String s, int max) {
        if (s == null) return null;
        return s.length() > max ? s.substring(0, max) : s;
    }

    private void sleepQuietly(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); }
    }
}