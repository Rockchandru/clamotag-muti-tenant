package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.dto.StaffPerformanceDTO;
import com.tamsen.rfidreport.model.PerformanceDailySummary;
import com.tamsen.rfidreport.repository.PerformanceDailySummaryRepository;
import com.tamsen.rfidreport.repository.PerformanceRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * PerformanceRollupService
 *
 * Builds the per-employee, per-date rollup rows for the Top / Low Performing
 * Staff and Role Compliance cards. The per-day arithmetic mirrors
 * PerformanceService.buildPerformanceList() exactly:
 *
 *   interval   = getIntervalMinutesForDesignation(normalizeDesignation(designation), date)
 *   expected   = interval >= 1440 ? 1 : ceil(480 / interval)          (8 h shift)
 *   actual     = bucket(debounce(times, 30 s), interval)              (distinct buckets)
 *   present    = actual > 0
 *
 * For a single-date window this is strictly identical to the OLD per-employee
 * computation (interval resolved against the same date). Phase 3 proves this
 * with a parity harness; Phase 4 adds idempotent persistence (upsert via the
 * unique business key); Phase 5 adds the scheduler. The entity + repository
 * are wired via the standard Spring beans.
 */
@Service
public class PerformanceRollupService {

    private static final Logger log = LoggerFactory.getLogger(PerformanceRollupService.class);

    private static final long   DEBOUNCE_SECONDS     = 30L;
    private static final int    DEFAULT_SHIFT_HOURS  = 8;

    private static final int    MAX_BUILD_RETRIES    = 3;
    private static final long   RETRY_BACKOFF_MS     = 300;

    private final PerformanceRepository              performanceRepository;
    private final PerformanceDailySummaryRepository  summaryRepository;
    private final SummaryService                     summaryService;

    // in-process lock per (client|date|location) so two threads on the same
    // instance never both build the same day at the same time (scheduler vs
    // a user-triggered build). DB-level protection still applies via the
    // unique key + @Version (needed for multi-instance / ShedLock).
    private final Map<String, Object> dayLocks = new ConcurrentHashMap<>();

    public PerformanceRollupService(PerformanceRepository performanceRepository,
                                    PerformanceDailySummaryRepository summaryRepository,
                                    SummaryService summaryService) {
        this.performanceRepository = performanceRepository;
        this.summaryRepository = summaryRepository;
        this.summaryService = summaryService;
    }

    // =====================================================================
    // WRITE PATH — compute + idempotently upsert one (client,date[,location])
    // =====================================================================

    /**
     * Compute and persist performance_daily rows for one client + one date.
     * Idempotent: the unique key (client_code, employee_no, performance_date)
     * is the business key — an existing row is updated, never duplicated.
     * Per-row failures are logged and skipped; the whole day is retried on
     * optimistic-lock / duplicate-key races.
     *
     * @return the persisted rows (subset actually written on partial failure)
     */
    public List<PerformanceDailySummary> buildDailyRows(String clientCode, LocalDate date, String location) {
        if (clientCode == null || clientCode.isBlank()) {
            log.warn("PerformanceRollupService.buildDailyRows called with blank clientCode; returning empty (no unscoped Main query)");
            return Collections.emptyList();
        }

        String lockKey = clientCode + "|" + date + "|" +
                (location == null || location.isBlank() ? "" : location.trim().toUpperCase(Locale.ROOT));
        Object lock = dayLocks.computeIfAbsent(lockKey, k -> new Object());
        synchronized (lock) {
            try {
                return buildDailyRowsWithRetry(clientCode, date, location);
            } finally {
                dayLocks.remove(lockKey, lock);
            }
        }
    }

    private List<PerformanceDailySummary> buildDailyRowsWithRetry(String clientCode, LocalDate date, String location) {
        Exception lastError = null;
        for (int attempt = 1; attempt <= MAX_BUILD_RETRIES; attempt++) {
            try {
                return doBuildDailyRows(clientCode, date, location);
            } catch (OptimisticLockingFailureException | DataIntegrityViolationException raceEx) {
                lastError = raceEx;
                log.warn("Performance rollup race on client={} date={} loc={} attempt={}/{}: {}",
                        clientCode, date, location, attempt, MAX_BUILD_RETRIES, raceEx.getMessage());
                sleepQuietly(RETRY_BACKOFF_MS * attempt);
            } catch (Exception ex) {
                lastError = ex;
                log.warn("Performance rollup build error client={} date={} loc={} attempt={}/{}: {}",
                        clientCode, date, location, attempt, MAX_BUILD_RETRIES, ex.getMessage());
                sleepQuietly(RETRY_BACKOFF_MS * attempt);
            }
        }
        log.error("Performance rollup build FAILED after {} attempts for client={} date={} loc={}: {}",
                MAX_BUILD_RETRIES, clientCode, date, location,
                lastError != null ? lastError.getMessage() : "unknown");
        return Collections.emptyList();
    }

    private List<PerformanceDailySummary> doBuildDailyRows(String clientCode, LocalDate date, String location) {
        List<PerformanceDailySummary> computed = computeDay(clientCode, date, location);

        List<PerformanceDailySummary> saved = new ArrayList<>(computed.size());
        int failed = 0;
        for (PerformanceDailySummary row : computed) {
            try {
                saved.add(upsertRow(row));
            } catch (Exception ex) {
                failed++;
                log.error("FAILED performance_daily row client={} emp={} date={}: {}",
                        clientCode, row.getEmployeeNo(), date, ex.getMessage());
            }
        }
        log.info("Performance rollup built client={} date={} loc={} computed={} saved={} failed={}",
                clientCode, date, location == null ? "ALL" : location, computed.size(), saved.size(), failed);
        return saved;
    }

    /** Find-or-new + save; converts a duplicate-key race into an update (mirrors DashboardDailyRollupService). */
    private PerformanceDailySummary upsertRow(PerformanceDailySummary row) {
        PerformanceDailySummary target = summaryRepository
                .findByClientCodeAndEmployeeNoAndPerformanceDate(
                        row.getClientCode(), row.getEmployeeNo(), row.getPerformanceDate())
                .orElseGet(PerformanceDailySummary::new);
        copyComputedFields(row, target);

        try {
            return summaryRepository.save(target);
        } catch (DataIntegrityViolationException dup) {
            // Another writer inserted the same (client, employee, date) between find() and save() —
            // re-fetch and UPDATE instead.
            log.info("Concurrent insert detected client={} emp={} date={}, converting to update",
                    row.getClientCode(), row.getEmployeeNo(), row.getPerformanceDate());
            PerformanceDailySummary existing = summaryRepository
                    .findByClientCodeAndEmployeeNoAndPerformanceDate(
                            row.getClientCode(), row.getEmployeeNo(), row.getPerformanceDate())
                    .orElseThrow(() -> dup);
            copyComputedFields(row, existing);
            return summaryRepository.save(existing);
        }
    }

    private void copyComputedFields(PerformanceDailySummary from, PerformanceDailySummary to) {
        to.setClientCode(from.getClientCode());
        to.setEmployeeNo(from.getEmployeeNo());
        to.setPerformanceDate(from.getPerformanceDate());
        to.setName(from.getName());
        to.setDesignation(from.getDesignation());
        to.setLocation(from.getLocation());
        to.setIntervalMinutes(from.getIntervalMinutes());
        to.setPresentFlag(from.isPresentFlag());
        to.setActualPunch(from.getActualPunch());
        to.setExpectedPunch(from.getExpectedPunch());
        to.setComputedAt(from.getComputedAt());
    }

    /** Startup backfill skip: does the client already have rows for this date? */
    public boolean dayExists(String clientCode, LocalDate date) {
        return summaryRepository.existsByClientCodeAndPerformanceDate(clientCode, date);
    }

    /** Nightly retention cleanup (rows older than the cutoff). */
    public int cleanupOlderThan(int retentionDays) {
        return summaryRepository.deleteOlderThan(LocalDate.now().minusDays(retentionDays));
    }

    private void sleepQuietly(long ms) {
        if (ms <= 0) return;
        try { Thread.sleep(ms); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); }
    }

    /**
     * Compute (do NOT persist) the performance_daily rows for one client + one date.
     * Uses the exact same queries and employee universe as the OLD path:
     * active roster (NameMapping) ∪ employees seen in swipes (Main).
     *
     * @param clientCode non-blank client code (scoped callers only — never unscoped)
     * @param date       performance date
     * @param location   null/blank = all locations for the client; else exact case-insensitive match
     */
    public List<PerformanceDailySummary> computeDay(String clientCode, LocalDate date, String location) {
        if (clientCode == null || clientCode.isBlank()) {
            log.warn("PerformanceRollupService.computeDay called with blank clientCode; returning empty (no unscoped Main query)");
            return Collections.emptyList();
        }

        List<Object[]> rosterRows = performanceRepository.fetchActiveRoster(clientCode, location);
        List<Object[]> swipes = performanceRepository.fetchRawSwipesForDateRange(date, date, location, clientCode);

        // employee_no -> {name, designation, location}; roster preferred, swipe row fallback (mirrors OLD)
        Map<String, String[]> meta = new LinkedHashMap<>();
        for (Object[] r : rosterRows) {
            String empNo = txt(r[0]);
            if (empNo == null || empNo.isBlank()) continue;
            meta.put(empNo, new String[]{txt(r[1]), txt(r[2]), txt(r[3])});
        }

        Map<String, List<LocalTime>> timesByEmp = new LinkedHashMap<>();
        for (Object[] row : swipes) {
            String empNo = txt(row[0]);
            if (empNo == null || empNo.isBlank()) continue;
            LocalDate rowDate = parseLocalDate(row[4]);
            LocalTime rowTime = parseLocalTime(row[5]);
            if (rowDate == null || rowTime == null) continue;
            meta.computeIfAbsent(empNo, k -> new String[]{txt(row[1]), txt(row[2]), txt(row[3])});
            timesByEmp.computeIfAbsent(empNo, k -> new ArrayList<>()).add(rowTime);
        }

        List<PerformanceDailySummary> rows = new ArrayList<>(meta.size());
        for (Map.Entry<String, String[]> e : meta.entrySet()) {
            String   empNo  = e.getKey();
            String[] m      = e.getValue();
            String   desig  = m[1];

            String normDesig = summaryService.normalizeDesignation(desig);
            long   interval  = Math.max(1, summaryService.getIntervalMinutesForDesignation(normDesig, date));
            long   expected  = computeExpectedForDay(interval);

            List<LocalTime> times     = timesByEmp.getOrDefault(empNo, Collections.emptyList());
            List<LocalTime> debounced = debounce(new ArrayList<>(times));
            long            actual    = bucket(debounced, interval);

            PerformanceDailySummary row = new PerformanceDailySummary();
            row.setClientCode(clientCode);
            row.setEmployeeNo(empNo);
            row.setPerformanceDate(date);
            row.setName(m[0]);
            row.setDesignation(desig);
            row.setLocation(m[2]);
            row.setIntervalMinutes(interval);
            row.setExpectedPunch(expected);
            row.setActualPunch(actual);
            row.setPresentFlag(actual > 0);
            row.setComputedAt(LocalDateTime.now());
            rows.add(row);
        }

        return rows;
    }

    /**
     * Windowed READ aggregation over the persisted performance_daily rows.
     * This reproduces EXACTLY the numbers OLD buildPerformanceList computes:
     *
     *   presentDays  = count of days with presentFlag=true (distinct swipe days)
     *   actualPunch  = SUM of per-day actual (debounced buckets)
     *   expectedPunch= expectedPerDay(interval resolved at window END) x windowDays
     *
     * Note the windowed expected is NOT a sum of the per-day expectedPunch
     * values: OLD grants every universe employee the full window length of
     * expected time, including swipe-only employees who have no data on most
     * calendar days. Summing per-day rows would undercount those employees,
     * so the windowed aggregation recomputes expected from the window span —
     * exactly like PerformanceService.buildPerformanceList().
     *
     * The universe is the distinct employee set in performance_daily within the
     * window (active roster ∪ window swipers) — identical to OLD's universe.
     *
     * @return per-employee windowed DTOs in employee order (as OLD returns)
     */
    public List<StaffPerformanceDTO> aggregateWindow(String clientCode, LocalDate fromDate, LocalDate toDate, String location) {
        if (clientCode == null || clientCode.isBlank()) {
            log.warn("PerformanceRollupService.aggregateWindow called with blank clientCode; returning empty (no unscoped read)");
            return Collections.emptyList();
        }
        if (fromDate == null) fromDate = LocalDate.now().minusDays(30);
        if (toDate == null)   toDate   = LocalDate.now();
        if (fromDate.isAfter(toDate)) return Collections.emptyList();

        int windowDays = (int) ChronoUnit.DAYS.between(fromDate, toDate) + 1;

        Map<String, String[]> meta = new LinkedHashMap<>();
        Map<String, long[]>   sums = new LinkedHashMap<>(); // {sumActual, presentDays}

        for (PerformanceDailySummary row : summaryRepository
                .findByClientCodeAndPerformanceDateBetween(clientCode, fromDate, toDate)) {
            String empNo = row.getEmployeeNo() == null ? null : row.getEmployeeNo().trim();
            if (empNo == null || empNo.isBlank()) continue;

            if (location != null && !location.isBlank()) {
                String rowLoc = row.getLocation() == null ? "" : row.getLocation().trim();
                if (!rowLoc.equalsIgnoreCase(location.trim())) continue;
            }

            meta.putIfAbsent(empNo, new String[]{
                    row.getName() == null ? "" : row.getName().trim(),
                    row.getDesignation() == null ? "" : row.getDesignation().trim(),
                    row.getLocation() == null ? "" : row.getLocation().trim()
            });

            long[] s = sums.computeIfAbsent(empNo, k -> new long[2]);
            s[0] += row.getActualPunch();
            if (row.isPresentFlag()) s[1]++;
        }

        List<StaffPerformanceDTO> out = new ArrayList<>(sums.size());
        for (Map.Entry<String, long[]> e : sums.entrySet()) {
            String empNo = e.getKey();
            long[] s = e.getValue();
            String[] m = meta.get(empNo);

            String normDesig = summaryService.normalizeDesignation(m[1]);
            long   interval  = Math.max(1, summaryService.getIntervalMinutesForDesignation(normDesig, toDate));
            long   expected  = computeExpectedForDay(interval) * windowDays;

            out.add(new StaffPerformanceDTO(
                    empNo, m[0], m[1], m[2],
                    (int) s[1], windowDays, s[0], expected));
        }
        return out;
    }

    private long computeExpectedForDay(long intervalMinutes) {
        if (intervalMinutes >= 1440) return 1L;
        return (long) Math.ceil((DEFAULT_SHIFT_HOURS * 60L) / (double) intervalMinutes);
    }

    private List<LocalTime> debounce(List<LocalTime> sorted) {
        List<LocalTime> out = new ArrayList<>();
        LocalTime last = null;
        for (LocalTime t : sorted) {
            if (last == null) { last = t; out.add(t); continue; }
            if (Duration.between(last, t).getSeconds() >= DEBOUNCE_SECONDS) {
                last = t;
                out.add(t);
            }
        }
        return out;
    }

    private long bucket(List<LocalTime> sorted, long intervalMinutes) {
        if (sorted.isEmpty()) return 0;
        Set<Long> buckets = new HashSet<>();
        for (LocalTime t : sorted) {
            long minuteOfDay = t.getHour() * 60L + t.getMinute();
            buckets.add(minuteOfDay / intervalMinutes);
        }
        return buckets.size();
    }

    private LocalDate parseLocalDate(Object o) {
        if (o == null) return null;
        try {
            if (o instanceof java.sql.Date)  return ((java.sql.Date) o).toLocalDate();
            if (o instanceof java.util.Date) return ((java.util.Date) o).toInstant()
                    .atZone(java.time.ZoneId.systemDefault()).toLocalDate();
            if (o instanceof LocalDate)      return (LocalDate) o;
            return LocalDate.parse(o.toString().trim());
        } catch (Exception ex) { log.debug("parseLocalDate failed: {}", o); return null; }
    }

    private LocalTime parseLocalTime(Object o) {
        if (o == null) return null;
        try {
            if (o instanceof java.sql.Time)      return ((java.sql.Time) o).toLocalTime();
            if (o instanceof java.sql.Timestamp) return ((java.sql.Timestamp) o).toLocalDateTime().toLocalTime();
            if (o instanceof LocalTime)          return (LocalTime) o;
            String s = o.toString().trim();
            if (s.contains(".")) s = s.substring(0, s.indexOf('.'));
            return LocalTime.parse(s);
        } catch (Exception ex) { log.debug("parseLocalTime failed: {}", o); return null; }
    }

    private String txt(Object o) {
        if (o == null) return "";
        String s = o.toString().trim();
        return s.isBlank() ? "" : s;
    }
}