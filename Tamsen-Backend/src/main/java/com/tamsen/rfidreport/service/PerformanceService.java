package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.dto.PagedResponse;
import com.tamsen.rfidreport.dto.PagedResponse.OverallSummary;
import com.tamsen.rfidreport.dto.RoleComplianceDTO;
import com.tamsen.rfidreport.dto.StaffPerformanceDTO;
import com.tamsen.rfidreport.repository.PerformanceDailySummaryRepository;
import com.tamsen.rfidreport.repository.PerformanceRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.Collectors;

/**
 * PerformanceService — final fixed version
 * ==========================================
 *
 * BUGS FIXED (all confirmed from production logs 2026-05-15 / 2026-05-16):
 *
 * BUG-1  client=null → full table scan across ALL clients → OOM / 23 s
 * ────────────────────────────────────────────────────────────────────────
 *   Login was clientCode=1001 but query ran with clientCode=null.
 *   Root fix is in PerformanceController.resolveClientCode() which now
 *   reads the clientCode from the JWT when the frontend omits it.
 *   Secondary guard here: if clientCode is still null/blank after the
 *   controller resolved it, we log WARN and return empty — never OOM.
 *
 * BUG-2  MemoKey mismatch: loc=null vs loc="" → double DB query
 * ──────────────────────────────────────────────────────────────
 *   Controller passes null (via blankToNull) but old memoKey() stored "".
 *   normalise() now trims + uppercases + collapses null/blank to ""
 *   so both always produce identical keys.
 *
 * BUG-3  60 s future.get() timeout too short
 * ────────────────────────────────────────────
 *   Cold 30-day single-client query takes ~23 s.
 *   Timeout raised to 120 s.  On timeout we do NOT fall back to a direct
 *   buildPerformanceList() call (that would fire a second concurrent scan).
 *   Instead we return empty and let the frontend retry — by then the
 *   async result will be in cache and return instantly.
 *
 * BUG-4  TTL removal raced across concurrent threads
 * ────────────────────────────────────────────────────
 *   MemoEntry now schedules its TTL removal exactly ONCE inside
 *   computeIfAbsent, not inside future.get() which ran per-thread.
 *
 * BUG-5  Filter + sort rebuilt on every page click
 * ──────────────────────────────────────────────────
 *   processedMemo (layer-2 cache) stores the filtered+sorted list per view.
 *   Page 2, 3, 4 … do only a subList() — zero re-sort cost.
 *
 * No business logic, scoring, sort order, API signatures, or
 * response shapes changed.
 */
@Service
public class PerformanceService {

    private static final Logger log = LoggerFactory.getLogger(PerformanceService.class);

    // ── tunables ──────────────────────────────────────────────────────────────
    private static final long   DEBOUNCE_SECONDS     = 30L;
    private static final int    DEFAULT_SHIFT_HOURS  = 8;
    private static final double COMPLIANCE_THRESHOLD = 50.0;

    /**
     * How long a memo entry lives after population.
     * 60 s: covers the dashboard burst (3 APIs in ~2 s) and fast page clicks,
     * without serving stale data for too long.
     */
    private static final long MEMO_TTL_SECONDS = 60L;

    /**
     * Timeout for future.get().
     * Single-client 30-day query: ~23 s observed.
     * 120 s gives plenty of headroom without risking the JwtAuthFilter timeout.
     */
    private static final long MEMO_GET_TIMEOUT_SECONDS = 120L;

    private static final Set<String> EXCLUDED_FROM_TOP = Set.of(
            "OUT SOURCE", "OUTSOURCE", "OUT-SOURCE"
    );

    @Autowired private PerformanceRepository performanceRepository;
    @Autowired private SummaryService        summaryService;
    @Autowired private PerformanceRollupService rollupService;
    @Autowired private PerformanceDailySummaryRepository performanceDailySummaryRepository;

    /**
     * Phase 7 rollback flag: when true the dashboard reads are served from the
     * rollup-backed performance_daily table (aggregateWindow); when false it
     * falls back to the legacy full Main scan (buildPerformanceList).
     */
    @Value("${app.performance-rollup.read-enabled:true}")
    private boolean rollupReadEnabled;

    /**
     * Phase 9 flag: when true the three dashboard views are served via DB-level
     * pagination (ORDER BY + ROW_NUMBER + rn BETWEEN ... over performance_daily).
     * When false they use the Phase 7 path (full aggregateWindow list + Java paging).
     */
    @Value("${app.performance-rollup.db-pagination-enabled:true}")
    private boolean dbPaginationEnabled;

    // ======================================================================
    //  MEMO LAYER 1 — raw performance list  (1 DB query per unique window)
    // ======================================================================

    /**
     * Immutable cache key.
     * ALWAYS built via memoKey() which normalises null/blank → "".
     * Guarantees "loc=null" and "loc=''" map to the SAME key.
     */
    private record MemoKey(String from, String to, String loc, String client) {}

    /** Wraps a future with a single scheduled TTL expiry (set exactly once). */
    private static final class MemoEntry {
        final CompletableFuture<List<StaffPerformanceDTO>> future = new CompletableFuture<>();
    }

    private final ConcurrentHashMap<MemoKey, MemoEntry>   memo          = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<ProcessedKey, Object> processedMemo = new ConcurrentHashMap<>();

    /**
     * Normalise a filter value for use in a MemoKey.
     * null / "" / "  " → ""
     * " ksv "          → "KSV"
     */
    private static String normalise(String s) {
        if (s == null || s.isBlank()) return "";
        return s.trim().toUpperCase(Locale.ROOT);
    }

    private MemoKey memoKey(LocalDate from, LocalDate to, String loc, String client) {
        return new MemoKey(
                from   == null ? "" : from.toString(),
                to     == null ? "" : to.toString(),
                normalise(loc),
                normalise(client));
    }

    /**
     * Returns the full (unfiltered) performance list for the given window.
     *
     * Thread-safety:
     *  computeIfAbsent is atomic → ONE MemoEntry per key ever.
     *  DB work runs in supplyAsync (off the map lock).
     *  TTL removal scheduled exactly once inside the lambda.
     *  All waiters share the same future — zero duplicate DB calls.
     */
    private List<StaffPerformanceDTO> getOrBuild(
            LocalDate fromDate, LocalDate toDate,
            String location, String clientCode) {

        // BUG-1 guard: refuse unscoped queries that would hit the entire DB
        if (isUnscopedClientCode(clientCode)) {
            log.warn("Unscoped clientCode detected (null/blank/MASTER) at performance build boundary; " +
                    "returning empty result to avoid unscoped Main scan. clientCode={}", clientCode);
            return Collections.emptyList();
        }

        MemoKey key = memoKey(fromDate, toDate, location, clientCode);

        final LocalDate fFrom   = fromDate;
        final LocalDate fTo     = toDate;
        final String    fLoc    = location;
        final String    fClient = clientCode;

        MemoEntry entry = memo.computeIfAbsent(key, k -> {
            // Runs at most ONCE per key — map lock held only for this tiny allocation.
            MemoEntry e = new MemoEntry();

            // TTL scheduled ONCE right here — no per-thread racing removals.
            CompletableFuture.delayedExecutor(MEMO_TTL_SECONDS, TimeUnit.SECONDS)
                    .execute(() -> {
                        memo.remove(key, e);
                        processedMemo.entrySet()
                                .removeIf(pe -> pe.getKey().memoKey().equals(key));
                        log.debug("MEMO EXPIRED key={}", key);
                    });

            // DB work off the map lock.
            CompletableFuture.supplyAsync(
                            () -> buildSource(fFrom, fTo, fLoc, fClient))
                    .whenComplete((result, ex) -> {
                        if (ex != null) {
                            log.error("performance build failed key={}: {}", key, ex.getMessage(), ex);
                            e.future.completeExceptionally(ex);
                            memo.remove(key, e);     // don't cache failures
                        } else {
                            e.future.complete(result);
                            log.info("MEMO POPULATED key={} rows={}", key, result.size());
                        }
                    });

            log.info("MEMO MISS → DB query scheduled: from={} to={} loc={} client={}",
                    fFrom, fTo, fLoc, fClient);
            return e;
        });

        try {
            return entry.future.get(MEMO_GET_TIMEOUT_SECONDS, TimeUnit.SECONDS);

        } catch (TimeoutException tex) {
            log.error("MEMO get() timed out ({}s) for key={} — returning empty; retry will hit cache",
                    MEMO_GET_TIMEOUT_SECONDS, key);
            // Do NOT fall back to direct buildPerformanceList() — that fires a second
            // concurrent full-table scan.  Return empty; the async result will be cached
            // by the time the frontend retries (~1-2 s later).
            return Collections.emptyList();

        } catch (Exception ex) {
            log.error("MEMO get() failed for key={}: {}", key, ex.getMessage(), ex);
            memo.remove(key, entry);
            return Collections.emptyList();
        }
    }

    /**
     * Phase 7: returns the raw performance list for the window.
     * Default: rollup-backed performance_daily (aggregateWindow), parity-proven
     * against the legacy Main scan.  Rollback path: set
     * app.performance-rollup.read-enabled=false to restore buildPerformanceList.
     */
    private List<StaffPerformanceDTO> buildSource(
            LocalDate fromDate, LocalDate toDate, String location, String clientCode) {
        if (rollupReadEnabled) {
            log.info("PERF READ from performance_daily (rollup): from={} to={} loc={} client={}",
                    fromDate, toDate, location, clientCode);
            return rollupService.aggregateWindow(clientCode, fromDate, toDate, location);
        }
        log.warn("PERF READ falling back to legacy Main scan (rollup-read disabled): client={}", clientCode);
        return buildPerformanceList(fromDate, toDate, location, clientCode);
    }

    // ======================================================================
    //  PHASE 9 — DB-LEVEL PAGINATION  (report.md §15.8)
    //  The DB performs ORDER BY + ROW_NUMBER + rn BETWEEN ... — Java never
    //  materialises the full employee list just to slice a page.  Results are
    //  parity-identical to the Java pipeline (verified by the plumbing test).
    // ======================================================================

    private static String strOf(Object o)     { return o == null ? "" : o.toString().trim(); }
    private static long   longOf(Object o)    { return o == null ? 0L : ((Number) o).longValue(); }
    private static int    intOf(Object o)     { return (int) longOf(o); }
    private static double doubleOf(Object o)  { return o == null ? 0.0 : ((Number) o).doubleValue(); }

    private OverallSummary summaryFromRow(Object[] r) {
        OverallSummary s = new OverallSummary();
        if (r == null || r.length == 0) return s;
        long total     = longOf(r[0]);
        long active    = longOf(r[1]);
        long absent    = longOf(r[2]);
        long compliant = longOf(r[4]);
        s.setTotalEmployees(total);
        s.setActiveEmployees(active);
        s.setAbsentEmployees(absent);
        s.setAvgPerformanceScore(doubleOf(r[3]));
        s.setTotalCompliant(compliant);
        s.setTotalNonCompliant(total - compliant);
        s.setOverallCompliancePercent(total > 0 ? (compliant * 100.0) / total : 0.0);
        return s;
    }

    private PagedResponse<StaffPerformanceDTO> staffPageFromDb(
            LocalDate fromDate, LocalDate toDate, String location, String clientCode,
            int page, int pageSize, boolean top) {

        if (isUnscopedClientCode(clientCode)) {
            log.warn("Unscoped clientCode (null/blank/MASTER) at DB-pagination boundary; returning empty. clientCode={}", clientCode);
            return new PagedResponse<>(
                    fromDate == null ? LocalDate.now().minusDays(30).toString() : fromDate.toString(),
                    toDate   == null ? LocalDate.now().toString()                : toDate.toString(),
                    location == null ? "ALL" : location.toUpperCase(),
                    page, pageSize, 0, buildStaffSummary(Collections.emptyList()), Collections.emptyList());
        }

        LocalDate fFrom = fromDate == null ? LocalDate.now().minusDays(30) : fromDate;
        LocalDate fTo   = toDate   == null ? LocalDate.now()               : toDate;
        if (fFrom.isAfter(fTo)) {
            return new PagedResponse<>(fFrom.toString(), fTo.toString(),
                    location == null ? "ALL" : location.toUpperCase(),
                    page, pageSize, 0, buildStaffSummary(Collections.emptyList()), Collections.emptyList());
        }

        int windowDays = (int) ChronoUnit.DAYS.between(fFrom, fTo) + 1;
        int startRank  = pageSize > 0 ? Math.max(1, (page - 1) * pageSize + 1) : 1;
        int endRank    = pageSize > 0 ? startRank + pageSize - 1 : Integer.MAX_VALUE;

        List<Object[]> rows = top
                ? performanceDailySummaryRepository.findTopPage(clientCode, fFrom, fTo, location, windowDays, startRank, endRank)
                : performanceDailySummaryRepository.findLowPage(clientCode, fFrom, fTo, location, windowDays, startRank, endRank);
        List<Object[]> sum = top
                ? performanceDailySummaryRepository.findTopSummary(clientCode, fFrom, fTo, location, windowDays)
                : performanceDailySummaryRepository.findLowSummary(clientCode, fFrom, fTo, location, windowDays);

        List<StaffPerformanceDTO> data = new ArrayList<>(rows.size());
        for (Object[] r : rows) {
            StaffPerformanceDTO d = new StaffPerformanceDTO(
                    strOf(r[0]), strOf(r[1]), strOf(r[2]), strOf(r[3]),
                    intOf(r[5]), windowDays, longOf(r[4]), longOf(r[6]) * windowDays);
            d.setRank(intOf(r[9]));
            data.add(d);
        }

        OverallSummary summary = summaryFromRow(sum.isEmpty() ? null : sum.get(0));
        return new PagedResponse<>(
                fFrom.toString(), fTo.toString(),
                location == null ? "ALL" : location.toUpperCase(),
                page, pageSize, summary.getTotalEmployees(), summary, data);
    }

    private PagedResponse<StaffPerformanceDTO> topPerformingStaffFromDb(
            LocalDate fromDate, LocalDate toDate, String location, String clientCode,
            int page, int pageSize) {
        return staffPageFromDb(fromDate, toDate, location, clientCode, page, pageSize, true);
    }

    private PagedResponse<StaffPerformanceDTO> lowPerformingStaffFromDb(
            LocalDate fromDate, LocalDate toDate, String location, String clientCode,
            int page, int pageSize) {
        return staffPageFromDb(fromDate, toDate, location, clientCode, page, pageSize, false);
    }

    private PagedResponse<RoleComplianceDTO> roleComplianceFromDb(
            LocalDate fromDate, LocalDate toDate, String location, String clientCode,
            int page, int pageSize) {

        if (isUnscopedClientCode(clientCode)) {
            log.warn("Unscoped clientCode (null/blank/MASTER) at DB-pagination boundary; returning empty. clientCode={}", clientCode);
            return new PagedResponse<>(
                    fromDate == null ? LocalDate.now().minusDays(30).toString() : fromDate.toString(),
                    toDate   == null ? LocalDate.now().toString()                : toDate.toString(),
                    location == null ? "ALL" : location.toUpperCase(),
                    page, pageSize, 0, buildComplianceSummary(Collections.emptyList()), Collections.emptyList());
        }

        LocalDate fFrom = fromDate == null ? LocalDate.now().minusDays(30) : fromDate;
        LocalDate fTo   = toDate   == null ? LocalDate.now()               : toDate;
        if (fFrom.isAfter(fTo)) {
            return new PagedResponse<>(fFrom.toString(), fTo.toString(),
                    location == null ? "ALL" : location.toUpperCase(),
                    page, pageSize, 0, buildComplianceSummary(Collections.emptyList()), Collections.emptyList());
        }

        int windowDays = (int) ChronoUnit.DAYS.between(fFrom, fTo) + 1;
        int startRank  = pageSize > 0 ? Math.max(1, (page - 1) * pageSize + 1) : 1;
        int endRank    = pageSize > 0 ? startRank + pageSize - 1 : Integer.MAX_VALUE;

        List<Object[]> rows = performanceDailySummaryRepository.findCompliancePage(
                clientCode, fFrom, fTo, location, windowDays, startRank, endRank);
        List<Object[]> sum = performanceDailySummaryRepository.findComplianceSummary(
                clientCode, fFrom, fTo, location, windowDays);
        List<Object[]> cnt = performanceDailySummaryRepository.countComplianceView(
                clientCode, fFrom, fTo, location, windowDays);

        long roleCount = cnt.isEmpty() ? 0 : longOf(cnt.get(0)[0]);

        List<RoleComplianceDTO> data = new ArrayList<>(rows.size());
        for (Object[] r : rows) {
            data.add(new RoleComplianceDTO(
                    strOf(r[0]), intOf(r[1]), intOf(r[2]), doubleOf(r[3]), longOf(r[4])));
        }

        OverallSummary summary = new OverallSummary();
        if (!sum.isEmpty()) {
            Object[] r = sum.get(0);
            long total     = longOf(r[0]);
            long compliant = longOf(r[1]);
            summary.setTotalEmployees(total);
            summary.setTotalCompliant(compliant);
            summary.setTotalNonCompliant(longOf(r[2]));
            summary.setOverallCompliancePercent(total > 0 ? (compliant * 100.0) / total : 0.0);
            summary.setAvgPerformanceScore(doubleOf(r[3]));
            summary.setActiveEmployees(compliant);
            summary.setAbsentEmployees(total - compliant);
        }

        return new PagedResponse<>(
                fFrom.toString(), fTo.toString(),
                location == null ? "ALL" : location.toUpperCase(),
                page, pageSize, roleCount, summary, data);
    }

    // ======================================================================
    //  MEMO LAYER 2 — filtered + sorted list per view  (zero re-sort cost)
    // ======================================================================

    private enum View { TOP, LOW, COMPLIANCE }

    private record ProcessedKey(MemoKey memoKey, View view) {}

    @SuppressWarnings("unchecked")
    private <T> List<T> getOrBuildProcessed(
            ProcessedKey pk,
            java.util.function.Supplier<List<T>> builder) {
        return (List<T>) processedMemo.computeIfAbsent(pk, k -> builder.get());
    }

    // ======================================================================
    //  1. TOP PERFORMING STAFF
    // ======================================================================

    public PagedResponse<StaffPerformanceDTO> getTopPerformingStaff(
            LocalDate fromDate, LocalDate toDate,
            String location, String clientCode,
            int page, int pageSize) {

        if (dbPaginationEnabled) {
            return topPerformingStaffFromDb(fromDate, toDate, location, clientCode, page, pageSize);
        }

        MemoKey      mk = memoKey(fromDate, toDate, location, clientCode);
        ProcessedKey pk = new ProcessedKey(mk, View.TOP);

        List<StaffPerformanceDTO> filtered = getOrBuildProcessed(pk, () -> {
            List<StaffPerformanceDTO> all = getOrBuild(fromDate, toDate, location, clientCode);

            List<StaffPerformanceDTO> f = all.stream()
                    .filter(d -> !isOutSource(d.getDesignation()))
                    .filter(d -> d.getPerformanceScore() >= 40.0)
                    .sorted(Comparator
                            .comparingDouble(StaffPerformanceDTO::getPerformanceScore).reversed()
                            .thenComparing(StaffPerformanceDTO::getName,
                                    Comparator.nullsLast(String::compareToIgnoreCase)))
                    .collect(Collectors.toList());

            assignRanks(f);
            return Collections.unmodifiableList(f);
        });

        OverallSummary            summary  = buildStaffSummary(filtered);
        List<StaffPerformanceDTO> pageData = paginate(filtered, page, pageSize);

        return new PagedResponse<>(
                fromDate.toString(), toDate.toString(),
                location == null ? "ALL" : location.toUpperCase(),
                page, pageSize, filtered.size(), summary, pageData);
    }

    // ======================================================================
    //  2. LOW PERFORMING STAFF
    // ======================================================================

    public PagedResponse<StaffPerformanceDTO> getLowPerformingStaff(
            LocalDate fromDate, LocalDate toDate,
            String location, String clientCode,
            int page, int pageSize) {

        if (dbPaginationEnabled) {
            return lowPerformingStaffFromDb(fromDate, toDate, location, clientCode, page, pageSize);
        }

        MemoKey      mk = memoKey(fromDate, toDate, location, clientCode);
        ProcessedKey pk = new ProcessedKey(mk, View.LOW);

        List<StaffPerformanceDTO> filtered = getOrBuildProcessed(pk, () -> {
            List<StaffPerformanceDTO> all = getOrBuild(fromDate, toDate, location, clientCode);

            List<StaffPerformanceDTO> f = all.stream()
                    .filter(d -> !isOutSource(d.getDesignation()))
                    .filter(d -> d.getPerformanceScore() < 40.0)
                    .sorted(Comparator
                            .comparingDouble(StaffPerformanceDTO::getPerformanceScore)
                            .thenComparing(StaffPerformanceDTO::getName,
                                    Comparator.nullsLast(String::compareToIgnoreCase))
                            .thenComparing(StaffPerformanceDTO::getEmployeeNo,
                                    Comparator.nullsLast(String::compareToIgnoreCase)))
                    .collect(Collectors.toList());

            assignRanks(f);
            return Collections.unmodifiableList(f);
        });

        OverallSummary            summary  = buildStaffSummary(filtered);
        List<StaffPerformanceDTO> pageData = paginate(filtered, page, pageSize);

        return new PagedResponse<>(
                fromDate.toString(), toDate.toString(),
                location == null ? "ALL" : location.toUpperCase(),
                page, pageSize, filtered.size(), summary, pageData);
    }

    // ======================================================================
    //  3. ROLE COMPLIANCE
    // ======================================================================

    public PagedResponse<RoleComplianceDTO> getRoleCompliance(
            LocalDate fromDate, LocalDate toDate,
            String location, String clientCode,
            int page, int pageSize) {

        if (dbPaginationEnabled) {
            return roleComplianceFromDb(fromDate, toDate, location, clientCode, page, pageSize);
        }

        MemoKey      mk = memoKey(fromDate, toDate, location, clientCode);
        ProcessedKey pk = new ProcessedKey(mk, View.COMPLIANCE);

        List<RoleComplianceDTO> roles = getOrBuildProcessed(pk, () -> {
            List<StaffPerformanceDTO> all = getOrBuild(fromDate, toDate, location, clientCode);

            Map<String, List<StaffPerformanceDTO>> byDesig = all.stream()
                    .collect(Collectors.groupingBy(
                            d -> d.getDesignation() == null || d.getDesignation().isBlank()
                                    ? "UNKNOWN"
                                    : summaryService.normalizeDesignation(d.getDesignation()),
                            LinkedHashMap::new,
                            Collectors.toList()));

            List<RoleComplianceDTO> r = new ArrayList<>();
            for (Map.Entry<String, List<StaffPerformanceDTO>> e : byDesig.entrySet()) {
                String desig = e.getKey();
                List<StaffPerformanceDTO> group = e.getValue();

                int total     = group.size();
                int compliant = (int) group.stream()
                        .filter(d -> d.getPerformanceScore() >= COMPLIANCE_THRESHOLD)
                        .count();
                double avgScore = group.stream()
                        .mapToDouble(StaffPerformanceDTO::getPerformanceScore)
                        .average().orElse(0.0);
                long intervalMin = summaryService.getIntervalMinutesForDesignation(
                        desig, toDate != null ? toDate : LocalDate.now());

                r.add(new RoleComplianceDTO(desig, total, compliant, avgScore, intervalMin));
            }

            r.sort(Comparator.comparingInt(RoleComplianceDTO::getTotalEmployees).reversed()
                    .thenComparing(
                            Comparator.comparingDouble(RoleComplianceDTO::getCompliancePercent).reversed())
                    .thenComparing(
                            Comparator.comparing(RoleComplianceDTO::getDesignation,
                                    Comparator.nullsLast(String::compareToIgnoreCase))));

            return Collections.unmodifiableList(r);
        });

        OverallSummary          summary  = buildComplianceSummary(roles);
        List<RoleComplianceDTO> pageData = paginate(roles, page, pageSize);

        return new PagedResponse<>(
                fromDate.toString(), toDate.toString(),
                location == null ? "ALL" : location.toUpperCase(),
                page, pageSize, roles.size(), summary, pageData);
    }

    // ======================================================================
    //  CORE — buildPerformanceList  (business logic unchanged)
    // ======================================================================

    private List<StaffPerformanceDTO> buildPerformanceList(
            LocalDate fromDate, LocalDate toDate,
            String location, String clientCode) {

        if (fromDate == null) fromDate = LocalDate.now().minusDays(30);
        if (toDate   == null) toDate   = LocalDate.now();

        int totalDays = (int) ChronoUnit.DAYS.between(fromDate, toDate) + 1;

        // ---- a) Active roster ----
        List<Object[]> rosterRows = performanceRepository.fetchActiveRoster(clientCode, location);

        int initCap = (int) (rosterRows.size() / 0.75f) + 1;
        Map<String, String[]> rosterMap = new LinkedHashMap<>(initCap);

        for (Object[] r : rosterRows) {
            String empNo = r[0] == null ? null : r[0].toString().trim();
            if (empNo == null || empNo.isBlank()) continue;
            rosterMap.put(empNo, new String[]{
                    r[1] == null ? "" : r[1].toString().trim(),
                    r[2] == null ? "" : r[2].toString().trim(),
                    r[3] == null ? "" : r[3].toString().trim()
            });
        }

        // ---- b) Raw swipes ----
        List<Object[]> rawSwipes = performanceRepository.fetchRawSwipesForDateRange(
                fromDate, toDate, location, clientCode);

        Map<String, List<Object[]>> swipesByEmp = new LinkedHashMap<>(initCap);

        for (Object[] row : rawSwipes) {
            String empNo = row[0] == null ? null : row[0].toString().trim();
            if (empNo == null || empNo.isBlank()) continue;

            rosterMap.computeIfAbsent(empNo, k -> new String[]{
                    row[1] == null ? "" : row[1].toString().trim(),
                    row[2] == null ? "" : row[2].toString().trim(),
                    row[3] == null ? "" : row[3].toString().trim()
            });

            swipesByEmp.computeIfAbsent(empNo, k -> new ArrayList<>()).add(row);
        }

        List<LocalDate>           dateRange = allDaysInRange(fromDate, toDate);
        List<StaffPerformanceDTO> results   = new ArrayList<>(rosterMap.size());

        // ---- c) Per-employee calculation (logic unchanged) ----
        for (Map.Entry<String, String[]> entry : rosterMap.entrySet()) {
            String   empNo    = entry.getKey();
            String[] meta     = entry.getValue();
            String   name     = meta[0];
            String   rawDesig = meta[1];
            String   empLoc   = meta[2];

            String normDesig       = summaryService.normalizeDesignation(rawDesig);
            long   intervalMinutes = Math.max(1,
                    summaryService.getIntervalMinutesForDesignation(normDesig, toDate));

            List<Object[]> empRows = swipesByEmp.getOrDefault(empNo, Collections.emptyList());

            Set<LocalDate>                  presentDaySet = new HashSet<>();
            Map<LocalDate, List<LocalTime>> timesByDay    = new TreeMap<>();

            for (Object[] row : empRows) {
                LocalDate rowDate = parseLocalDate(row[4]);
                LocalTime rowTime = parseLocalTime(row[5]);
                if (rowDate == null || rowTime == null) continue;
                presentDaySet.add(rowDate);
                timesByDay.computeIfAbsent(rowDate, k -> new ArrayList<>()).add(rowTime);
            }

            timesByDay.values().forEach(Collections::sort);

            long actualPunch   = 0;
            long expectedPunch = 0;

            for (LocalDate day : dateRange) {
                expectedPunch += computeExpectedForDay(intervalMinutes);
                List<LocalTime> dayTimes = timesByDay.getOrDefault(day, Collections.emptyList());
                if (dayTimes.isEmpty()) continue;
                actualPunch += bucket(debounce(dayTimes), intervalMinutes);
            }

            results.add(new StaffPerformanceDTO(
                    empNo, name, rawDesig, empLoc,
                    presentDaySet.size(), totalDays,
                    actualPunch, expectedPunch));
        }

        return results;
    }

    // ======================================================================
    //  SUMMARY BUILDERS  (unchanged)
    // ======================================================================

    private OverallSummary buildStaffSummary(List<StaffPerformanceDTO> all) {
        OverallSummary s = new OverallSummary();
        s.setTotalEmployees(all.size());
        s.setActiveEmployees(all.stream().filter(d -> d.getActualPunch() > 0).count());
        s.setAbsentEmployees(all.stream().filter(d -> d.getActualPunch() == 0).count());
        double avg = all.stream().mapToDouble(StaffPerformanceDTO::getPerformanceScore)
                .average().orElse(0.0);
        s.setAvgPerformanceScore(avg);
        long compliant    = all.stream()
                .filter(d -> d.getPerformanceScore() >= COMPLIANCE_THRESHOLD).count();
        s.setTotalCompliant(compliant);
        s.setTotalNonCompliant(all.size() - compliant);
        s.setOverallCompliancePercent(
                all.isEmpty() ? 0.0 : (compliant * 100.0) / all.size());
        return s;
    }

    private OverallSummary buildComplianceSummary(List<RoleComplianceDTO> roles) {
        OverallSummary s = new OverallSummary();
        long total     = roles.stream().mapToLong(RoleComplianceDTO::getTotalEmployees).sum();
        long compliant = roles.stream().mapToLong(RoleComplianceDTO::getCompliantEmployees).sum();
        s.setTotalEmployees(total);
        s.setTotalCompliant(compliant);
        s.setTotalNonCompliant(roles.stream().mapToLong(RoleComplianceDTO::getNonCompliantEmployees).sum());
        s.setOverallCompliancePercent(total > 0 ? (compliant * 100.0) / total : 0.0);
        s.setAvgPerformanceScore(roles.stream()
                .mapToDouble(RoleComplianceDTO::getAvgPerformanceScore).average().orElse(0.0));
        s.setActiveEmployees(compliant);
        s.setAbsentEmployees(total - compliant);
        return s;
    }

    // ======================================================================
    //  PRIVATE HELPERS  (unchanged)
    // ======================================================================

    private boolean isOutSource(String designation) {
        if (designation == null || designation.isBlank()) return false;
        return EXCLUDED_FROM_TOP.contains(summaryService.normalizeDesignation(designation));
    }

    /**
     * Temporary Phase-1 safety guard: null/blank/legacy "MASTER" all mean
     * "no tenant selected" (GLOBAL scope) — never let one through to the
     * raw Main query. This is defense-in-depth behind the controller guard
     * and is NOT the permanent fix (Phase 7+ moves reads onto performance_daily).
     */
    private boolean isUnscopedClientCode(String clientCode) {
        if (clientCode == null || clientCode.isBlank()) {
            return true;
        }
        return "MASTER".equalsIgnoreCase(clientCode);
    }

    private long computeExpectedForDay(long intervalMinutes) {
        if (intervalMinutes >= 1440) return 1L;
        return (long) Math.ceil((DEFAULT_SHIFT_HOURS * 60L) / (double) intervalMinutes);
    }

    private List<LocalTime> debounce(List<LocalTime> sorted) {
        List<LocalTime> out  = new ArrayList<>();
        LocalTime       last = null;
        for (LocalTime t : sorted) {
            if (last == null) { last = t; out.add(t); continue; }
            if (Duration.between(last, t).getSeconds() >= DEBOUNCE_SECONDS) {
                last = t; out.add(t);
            }
        }
        return out;
    }

    private long bucket(List<LocalTime> sorted, long intervalMinutes) {
        if (sorted.isEmpty()) return 0;
        Set<Long> buckets = new HashSet<>();
        for (LocalTime t : sorted)
            buckets.add((t.getHour() * 60L + t.getMinute()) / intervalMinutes);
        return buckets.size();
    }

    private List<LocalDate> allDaysInRange(LocalDate from, LocalDate to) {
        List<LocalDate> days = new ArrayList<>();
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) days.add(d);
        return days;
    }

    private <T> List<T> paginate(List<T> all, int page, int pageSize) {
        if (pageSize <= 0) return all;
        int from = Math.max(0, (page - 1) * pageSize);
        int to   = Math.min(all.size(), from + pageSize);
        if (from >= all.size()) return Collections.emptyList();
        return all.subList(from, to);
    }

    private void assignRanks(List<StaffPerformanceDTO> list) {
        for (int i = 0; i < list.size(); i++) list.get(i).setRank(i + 1);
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
}







/*



// new code live issues pagination

package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.dto.PagedResponse;
import com.tamsen.rfidreport.dto.PagedResponse.OverallSummary;
import com.tamsen.rfidreport.dto.RoleComplianceDTO;
import com.tamsen.rfidreport.dto.StaffPerformanceDTO;
import com.tamsen.rfidreport.repository.PerformanceRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;


*/
/**
 * PerformanceService  (final optimized version)
 * ==============================================
 * PERFORMANCE FIXES (no business logic changed):
 *
 *  FIX 1 — CompletableFuture memo  (solves 5× MEMO MISS seen in logs)
 *  ─────────────────────────────────────────────────────────────────────
 *  Previous problem:
 *    ConcurrentHashMap + putIfAbsent did NOT block concurrent threads.
 *    All 5 threads called memo.get() at the same millisecond → all got
 *    null → all fired DB queries simultaneously → still 5× DB hits.
 *
 *  Fix:
 *    computeIfAbsent() is ATOMIC. The FIRST thread creates a
 *    CompletableFuture and starts computing. Every other thread calling
 *    computeIfAbsent() with the same key gets back the SAME future and
 *    blocks on future.get() until the first thread finishes.
 *    Result: exactly 1 DB query per unique (from, to, location, client).
 *
 *  FIX 2 — Date list pre-computed once outside employee loop
 *  ──────────────────────────────────────────────────────────
 *  allDaysInRange() was called inside the per-employee loop, creating
 *  the same List<LocalDate> N times. Now computed once and reused.
 *
 *  FIX 3 — Pre-sized maps and result list
 *  ────────────────────────────────────────
 *  rosterMap, swipesByEmp, and results list are sized from roster count
 *  to avoid repeated HashMap rehashing and ArrayList array copies.
 *
 * ALL business logic, scoring, sort orders, filters, summaries,
 * and pagination are IDENTICAL to the original version.
 *//*


@Service
public class PerformanceService {

    private static final Logger log = LoggerFactory.getLogger(PerformanceService.class);

    // ---- tunables ----
    private static final long   DEBOUNCE_SECONDS    = 30L;
    private static final int    DEFAULT_SHIFT_HOURS  = 8;
    private static final double COMPLIANCE_THRESHOLD = 50.0;


*/
/**
     * How long (seconds) a memo entry is kept before expiry.
     * 10 seconds covers the entire dashboard burst (all APIs fire
     * within ~2s of each other) without serving stale data later.
     *//*


    private static final long MEMO_TTL_SECONDS = 10L;

    private static final Set<String> EXCLUDED_FROM_TOP = Set.of(
            "OUT SOURCE", "OUTSOURCE", "OUT-SOURCE"
    );

    @Autowired private PerformanceRepository performanceRepository;
    @Autowired private SummaryService        summaryService;

    // ======================================================================
    //  MEMO CACHE — CompletableFuture based (atomic, blocks waiters)
    // ======================================================================


*/
/** Immutable cache key — one per unique (fromDate, toDate, location, clientCode). *//*


    private record MemoKey(String from, String to, String loc, String client) {}


*/
/**
     * Thread-safe memo store.
     * Value is a CompletableFuture so concurrent threads with the same key
     * block on the SAME future instead of each firing a separate DB query.
     *//*


    private final ConcurrentHashMap<MemoKey, CompletableFuture<List<StaffPerformanceDTO>>> memo
            = new ConcurrentHashMap<>();


*/
/**
     * Returns the performance list for the given params.
     *
     * How it works:
     *   Thread 1 → computeIfAbsent → key absent → creates future → starts DB query
     *   Thread 2 → computeIfAbsent → key present → gets same future → blocks on future.get()
     *   Thread 3 → computeIfAbsent → key present → gets same future → blocks on future.get()
     *   Thread 1 finishes → future.complete(result)
     *   Thread 2 & 3 unblock instantly → return same result
     *
     *   After MEMO_TTL_SECONDS the key is removed so the next request
     *   gets fresh data from DB.
     *//*


    private List<StaffPerformanceDTO> getOrBuild(
            LocalDate fromDate, LocalDate toDate,
            String location, String clientCode) {

        MemoKey key = new MemoKey(
                fromDate   == null ? "" : fromDate.toString(),
                toDate     == null ? "" : toDate.toString(),
                location   == null ? "" : location,
                clientCode == null ? "" : clientCode);

        try {
            CompletableFuture<List<StaffPerformanceDTO>> future =
                    memo.computeIfAbsent(key, k -> {
                        // Only ONE thread reaches here per key.
                        // All other threads get back this same future from computeIfAbsent.
                        log.info("MEMO MISS → DB query: from={} to={} loc={} client={}",
                                fromDate, toDate, location, clientCode);

                        CompletableFuture<List<StaffPerformanceDTO>> f = new CompletableFuture<>();
                        try {
                            List<StaffPerformanceDTO> result =
                                    buildPerformanceList(fromDate, toDate, location, clientCode);
                            f.complete(result);
                        } catch (Exception ex) {
                            f.completeExceptionally(ex);
                            memo.remove(key); // don't cache failures
                        }
                        return f;
                    });

            // Block until the result is ready (instant if already computed).
            List<StaffPerformanceDTO> result = future.get();

            // Schedule TTL expiry — remove this key after MEMO_TTL_SECONDS
            // so the next request after the window gets fresh data.
            CompletableFuture.delayedExecutor(MEMO_TTL_SECONDS, TimeUnit.SECONDS)
                    .execute(() -> memo.remove(key, future));

            return result;

        } catch (Exception ex) {
            log.error("getOrBuild failed for key={}: {}", key, ex.getMessage(), ex);
            // Fallback: compute directly without caching so the request still succeeds
            return buildPerformanceList(fromDate, toDate, location, clientCode);
        }
    }

    // ======================================================================
    //  1. TOP PERFORMING STAFF
    // ======================================================================

    public PagedResponse<StaffPerformanceDTO> getTopPerformingStaff(
            LocalDate fromDate, LocalDate toDate,
            String location, String clientCode,
            int page, int pageSize) {

        List<StaffPerformanceDTO> all = getOrBuild(fromDate, toDate, location, clientCode);

        List<StaffPerformanceDTO> filtered = all.stream()
                .filter(d -> !isOutSource(d.getDesignation()))
                .filter(d -> d.getPerformanceScore() >= 40.0)
                .collect(Collectors.toList());

        filtered.sort(Comparator
                .comparingDouble(StaffPerformanceDTO::getPerformanceScore).reversed()
                .thenComparing(StaffPerformanceDTO::getName,
                        Comparator.nullsLast(String::compareToIgnoreCase)));

        assignRanks(filtered);
        OverallSummary summary = buildStaffSummary(filtered);
        List<StaffPerformanceDTO> pageData = paginate(filtered, page, pageSize);

        return new PagedResponse<>(
                fromDate.toString(), toDate.toString(),
                location == null ? "ALL" : location.toUpperCase(),
                page, pageSize, filtered.size(), summary, pageData);
    }

    // ======================================================================
    //  2. LOW PERFORMING STAFF
    // ======================================================================

    public PagedResponse<StaffPerformanceDTO> getLowPerformingStaff(
            LocalDate fromDate, LocalDate toDate,
            String location, String clientCode,
            int page, int pageSize) {

        List<StaffPerformanceDTO> all = getOrBuild(fromDate, toDate, location, clientCode);

        List<StaffPerformanceDTO> filtered = all.stream()
                .filter(d -> !isOutSource(d.getDesignation()))
                .filter(d -> d.getPerformanceScore() < 40.0)
                .collect(Collectors.toList());

        filtered.sort(Comparator
                .comparingDouble(StaffPerformanceDTO::getPerformanceScore)
                .thenComparing(StaffPerformanceDTO::getName,
                        Comparator.nullsLast(String::compareToIgnoreCase)));

        assignRanks(filtered);
        OverallSummary summary = buildStaffSummary(filtered);
        List<StaffPerformanceDTO> pageData = paginate(filtered, page, pageSize);

        return new PagedResponse<>(
                fromDate.toString(), toDate.toString(),
                location == null ? "ALL" : location.toUpperCase(),
                page, pageSize, filtered.size(), summary, pageData);
    }

    // ======================================================================
    //  3. ROLE COMPLIANCE
    // ======================================================================

    public PagedResponse<RoleComplianceDTO> getRoleCompliance(
            LocalDate fromDate, LocalDate toDate,
            String location, String clientCode,
            int page, int pageSize) {

        List<StaffPerformanceDTO> all = getOrBuild(fromDate, toDate, location, clientCode);

        Map<String, List<StaffPerformanceDTO>> byDesig = all.stream()
                .collect(Collectors.groupingBy(
                        d -> d.getDesignation() == null || d.getDesignation().isBlank()
                                ? "UNKNOWN"
                                : summaryService.normalizeDesignation(d.getDesignation()),
                        LinkedHashMap::new,
                        Collectors.toList()));

        List<RoleComplianceDTO> roles = new ArrayList<>();
        for (Map.Entry<String, List<StaffPerformanceDTO>> entry : byDesig.entrySet()) {
            String desig = entry.getKey();
            List<StaffPerformanceDTO> group = entry.getValue();

            int total     = group.size();
            int compliant = (int) group.stream()
                    .filter(d -> d.getPerformanceScore() >= COMPLIANCE_THRESHOLD)
                    .count();

            double avgScore = group.stream()
                    .mapToDouble(StaffPerformanceDTO::getPerformanceScore)
                    .average().orElse(0.0);

            long intervalMin = summaryService.getIntervalMinutesForDesignation(
                    desig, toDate != null ? toDate : LocalDate.now());

            roles.add(new RoleComplianceDTO(desig, total, compliant, avgScore, intervalMin));
        }

        roles.sort(
                Comparator.comparingInt(RoleComplianceDTO::getTotalEmployees).reversed()
                        .thenComparing(
                                Comparator.comparingDouble(RoleComplianceDTO::getCompliancePercent).reversed())
                        .thenComparing(
                                Comparator.comparing(RoleComplianceDTO::getDesignation,
                                        Comparator.nullsLast(String::compareToIgnoreCase))));

        OverallSummary summary = buildComplianceSummary(roles);
        List<RoleComplianceDTO> pageData = paginate(roles, page, pageSize);

        return new PagedResponse<>(
                fromDate.toString(), toDate.toString(),
                location == null ? "ALL" : location.toUpperCase(),
                page, pageSize, roles.size(), summary, pageData);
    }

    // ======================================================================
    //  CORE — buildPerformanceList
    //  Fixes: pre-sized maps, date list computed once before employee loop
    // ======================================================================

    private List<StaffPerformanceDTO> buildPerformanceList(
            LocalDate fromDate, LocalDate toDate,
            String location, String clientCode) {

        if (fromDate == null) fromDate = LocalDate.now().minusDays(30);
        if (toDate   == null) toDate   = LocalDate.now();

        int totalDays = (int) ChronoUnit.DAYS.between(fromDate, toDate) + 1;

        // ---- a) Active roster ----
        List<Object[]> rosterRows = performanceRepository.fetchActiveRoster(clientCode, location);

        // FIX: pre-size map from roster count — avoids repeated HashMap rehashing
        int initCap = (int) (rosterRows.size() / 0.75f) + 1;
        Map<String, String[]> rosterMap = new LinkedHashMap<>(initCap);

        for (Object[] r : rosterRows) {
            String empNo = r[0] == null ? null : r[0].toString().trim();
            if (empNo == null || empNo.isBlank()) continue;
            rosterMap.put(empNo, new String[]{
                    r[1] == null ? "" : r[1].toString().trim(),
                    r[2] == null ? "" : r[2].toString().trim(),
                    r[3] == null ? "" : r[3].toString().trim()
            });
        }

        // ---- b) Raw swipes ----
        List<Object[]> rawSwipes = performanceRepository.fetchRawSwipesForDateRange(
                fromDate, toDate, location, clientCode);

        // FIX: pre-sized
        Map<String, List<Object[]>> swipesByEmp = new LinkedHashMap<>(initCap);

        for (Object[] row : rawSwipes) {
            String empNo = row[0] == null ? null : row[0].toString().trim();
            if (empNo == null || empNo.isBlank()) continue;

            rosterMap.computeIfAbsent(empNo, k -> new String[]{
                    row[1] == null ? "" : row[1].toString().trim(),
                    row[2] == null ? "" : row[2].toString().trim(),
                    row[3] == null ? "" : row[3].toString().trim()
            });

            swipesByEmp.computeIfAbsent(empNo, k -> new ArrayList<>()).add(row);
        }

        // FIX: compute date list ONCE — previously rebuilt inside every employee iteration
        // (1000 employees × 30 days = 30,000 redundant LocalDate allocations before)
        List<LocalDate> dateRange = allDaysInRange(fromDate, toDate);

        // FIX: pre-size result list
        List<StaffPerformanceDTO> results = new ArrayList<>(rosterMap.size());

        // ---- c) Per-employee calculation (all logic unchanged) ----
        for (Map.Entry<String, String[]> entry : rosterMap.entrySet()) {
            String   empNo    = entry.getKey();
            String[] meta     = entry.getValue();
            String   name     = meta[0];
            String   rawDesig = meta[1];
            String   empLoc   = meta[2];

            String normDesig       = summaryService.normalizeDesignation(rawDesig);
            long   intervalMinutes = Math.max(1,
                    summaryService.getIntervalMinutesForDesignation(normDesig, toDate));

            List<Object[]> empRows = swipesByEmp.getOrDefault(empNo, Collections.emptyList());

            Set<LocalDate>                  presentDaySet = new HashSet<>();
            Map<LocalDate, List<LocalTime>> timesByDay    = new TreeMap<>();

            for (Object[] row : empRows) {
                LocalDate rowDate = parseLocalDate(row[4]);
                LocalTime rowTime = parseLocalTime(row[5]);
                if (rowDate == null || rowTime == null) continue;
                presentDaySet.add(rowDate);
                timesByDay.computeIfAbsent(rowDate, k -> new ArrayList<>()).add(rowTime);
            }

            timesByDay.values().forEach(Collections::sort);

            long actualPunch   = 0;
            long expectedPunch = 0;

            // FIX: reuse pre-built dateRange — not rebuilt per employee
            for (LocalDate day : dateRange) {
                expectedPunch += computeExpectedForDay(intervalMinutes);

                List<LocalTime> dayTimes = timesByDay.getOrDefault(day, Collections.emptyList());
                if (dayTimes.isEmpty()) continue;

                List<LocalTime> debounced = debounce(dayTimes);
                actualPunch += bucket(debounced, intervalMinutes);
            }

            results.add(new StaffPerformanceDTO(
                    empNo, name, rawDesig, empLoc,
                    presentDaySet.size(), totalDays,
                    actualPunch, expectedPunch));
        }

        return results;
    }

    // ======================================================================
    //  SUMMARY BUILDERS  (unchanged)
    // ======================================================================

    private OverallSummary buildStaffSummary(List<StaffPerformanceDTO> all) {
        OverallSummary s = new OverallSummary();
        s.setTotalEmployees(all.size());
        s.setActiveEmployees(all.stream().filter(d -> d.getActualPunch() > 0).count());
        s.setAbsentEmployees(all.stream().filter(d -> d.getActualPunch() == 0).count());

        double avg = all.stream()
                .mapToDouble(StaffPerformanceDTO::getPerformanceScore)
                .average().orElse(0.0);
        s.setAvgPerformanceScore(avg);

        long compliant    = all.stream()
                .filter(d -> d.getPerformanceScore() >= COMPLIANCE_THRESHOLD).count();
        long nonCompliant = all.size() - compliant;
        s.setTotalCompliant(compliant);
        s.setTotalNonCompliant(nonCompliant);
        s.setOverallCompliancePercent(
                all.isEmpty() ? 0.0 : (compliant * 100.0) / all.size());

        return s;
    }

    private OverallSummary buildComplianceSummary(List<RoleComplianceDTO> roles) {
        OverallSummary s = new OverallSummary();

        long total        = roles.stream().mapToLong(RoleComplianceDTO::getTotalEmployees).sum();
        long compliant    = roles.stream().mapToLong(RoleComplianceDTO::getCompliantEmployees).sum();
        long nonCompliant = roles.stream().mapToLong(RoleComplianceDTO::getNonCompliantEmployees).sum();

        s.setTotalEmployees(total);
        s.setTotalCompliant(compliant);
        s.setTotalNonCompliant(nonCompliant);
        s.setOverallCompliancePercent(total > 0 ? (compliant * 100.0) / total : 0.0);

        double avgScore = roles.stream()
                .mapToDouble(RoleComplianceDTO::getAvgPerformanceScore)
                .average().orElse(0.0);
        s.setAvgPerformanceScore(avgScore);

        s.setActiveEmployees(compliant);
        s.setAbsentEmployees(nonCompliant);

        return s;
    }

    // ======================================================================
    //  PRIVATE HELPERS  (all unchanged)
    // ======================================================================

    private boolean isOutSource(String designation) {
        if (designation == null || designation.isBlank()) return false;
        String norm = summaryService.normalizeDesignation(designation);
        return EXCLUDED_FROM_TOP.contains(norm);
    }

    private long computeExpectedForDay(long intervalMinutes) {
        if (intervalMinutes >= 1440) return 1L;
        long shiftMinutes = DEFAULT_SHIFT_HOURS * 60L;
        return (long) Math.ceil(shiftMinutes / (double) intervalMinutes);
    }

    private List<LocalTime> debounce(List<LocalTime> sorted) {
        List<LocalTime> out  = new ArrayList<>();
        LocalTime       last = null;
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

    private List<LocalDate> allDaysInRange(LocalDate from, LocalDate to) {
        List<LocalDate> days = new ArrayList<>();
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) days.add(d);
        return days;
    }

    private <T> List<T> paginate(List<T> all, int page, int pageSize) {
        if (pageSize <= 0) return all;
        int from = Math.max(0, (page - 1) * pageSize);
        int to   = Math.min(all.size(), from + pageSize);
        if (from >= all.size()) return Collections.emptyList();
        return all.subList(from, to);
    }

    private void assignRanks(List<StaffPerformanceDTO> list) {
        for (int i = 0; i < list.size(); i++) list.get(i).setRank(i + 1);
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
}
*/


















// old code backup

/*
package com.tamsen.rfidreport.service;
import com.tamsen.rfidreport.dto.PagedResponse;
import com.tamsen.rfidreport.dto.PagedResponse.OverallSummary;
import com.tamsen.rfidreport.dto.RoleComplianceDTO;
import com.tamsen.rfidreport.dto.StaffPerformanceDTO;
import com.tamsen.rfidreport.repository.PerformanceRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

*/
/**
 * PerformanceService  (full rewrite)
 * ====================================
 * Fixes in this version:
 *  1. performanceScore / avgPerformanceScore always rounded to 2 dp
 *     → frontend never sees scientific notation (9.68E-4 → 0.0)
 *  2. Top API skips "Out Source" designation employees
 *  3. All 3 APIs support pagination (page / pageSize)
 *  4. All 3 APIs return OverallSummary for the frontend header totals
 *  5. Low API: all locations, sorted ascending by score (worst first)
 *
 * Design rule: ALL business logic lives here.
 * Repository only does plain data-fetch — no aggregation queries.
 *//*

@Service
public class PerformanceService {

    private static final Logger log = LoggerFactory.getLogger(PerformanceService.class);

    // ---- tunables ----
    private static final long   DEBOUNCE_SECONDS          = 30L;
    private static final int    DEFAULT_SHIFT_HOURS        = 8;
    private static final double COMPLIANCE_THRESHOLD       = 50.0;

    */
/**
     * Designations excluded from the TOP performer list.
     * Normalized (upper-case, spaces normalised) values.
     *//*

    private static final Set<String> EXCLUDED_FROM_TOP = Set.of(
            "OUT SOURCE",
            "OUTSOURCE",
            "OUT-SOURCE"
    );

    @Autowired private PerformanceRepository performanceRepository;
    @Autowired private SummaryService        summaryService;

    // ======================================================================
    //  1. TOP PERFORMING STAFF  (paginated, OutSource excluded)
    // ======================================================================

    */
/**
     * @param fromDate   window start
     * @param toDate     window end
     * @param location   optional filter (null = all locations)
     * @param clientCode optional client filter
     * @param page       1-based page number
     * @param pageSize   records per page (default 10)
     *//*

    public PagedResponse<StaffPerformanceDTO> getTopPerformingStaff(
            LocalDate fromDate, LocalDate toDate,
            String location, String clientCode,
            int page, int pageSize) {

        List<StaffPerformanceDTO> all = buildPerformanceList(fromDate, toDate, location, clientCode);

       */
/* // ✅ Exclude Out Source employees from top list
        List<StaffPerformanceDTO> filtered = all.stream()
                .filter(d -> !isOutSource(d.getDesignation()))
                .collect(Collectors.toList());*//*


        // ✅ Exclude Out Source employees + only show score >= 40
        List<StaffPerformanceDTO> filtered = all.stream()
                .filter(d -> !isOutSource(d.getDesignation()))
                .filter(d -> d.getPerformanceScore() >= 40.0)
                .collect(Collectors.toList());

        // Sort: highest score first → tie-break by name
        filtered.sort(Comparator
                .comparingDouble(StaffPerformanceDTO::getPerformanceScore).reversed()
                .thenComparing(StaffPerformanceDTO::getName,
                        Comparator.nullsLast(String::compareToIgnoreCase)));

        // Assign ranks on full sorted list before slicing
        assignRanks(filtered);

        // Build overall summary BEFORE slicing
        OverallSummary summary = buildStaffSummary(filtered);

        // Paginate
        List<StaffPerformanceDTO> pageData = paginate(filtered, page, pageSize);

        return new PagedResponse<>(
                fromDate.toString(), toDate.toString(),
                location == null ? "ALL" : location.toUpperCase(),
                page, pageSize, filtered.size(), summary, pageData);
    }

    // ======================================================================
    //  2. LOW PERFORMING STAFF  (paginated, all locations, worst first)
    // ======================================================================

    */
/**
     * @param fromDate   window start
     * @param toDate     window end
     * @param location   optional filter (null = all locations)
     * @param clientCode optional client filter
     * @param page       1-based page number
     * @param pageSize   records per page (default 10)
     *//*


    public PagedResponse<StaffPerformanceDTO> getLowPerformingStaff(
            LocalDate fromDate, LocalDate toDate,
            String location, String clientCode,
            int page, int pageSize) {

        List<StaffPerformanceDTO> all =
                buildPerformanceList(fromDate, toDate, location, clientCode);

       */
/* // ✅ Exclude Out Source employees
        List<StaffPerformanceDTO> filtered = all.stream()
                .filter(d -> !isOutSource(d.getDesignation()))
                .collect(Collectors.toList());

        // ✅ Sort: highest percentage first (DESC)
        filtered.sort(Comparator
                .comparingDouble(StaffPerformanceDTO::getPerformanceScore)
                .reversed()
                .thenComparing(StaffPerformanceDTO::getName,
                        Comparator.nullsLast(String::compareToIgnoreCase)));*//*



        // ✅ Exclude Out Source employees + only show score < 40 (true low performers)
        List<StaffPerformanceDTO> filtered = all.stream()
                .filter(d -> !isOutSource(d.getDesignation()))
                .filter(d -> d.getPerformanceScore() < 40.0)
                .collect(Collectors.toList());

// ✅ Sort: lowest score first (ASC) — worst performers at the top
        filtered.sort(Comparator
                .comparingDouble(StaffPerformanceDTO::getPerformanceScore)
                .thenComparing(StaffPerformanceDTO::getName,
                        Comparator.nullsLast(String::compareToIgnoreCase)));

        // Assign ranks
        assignRanks(filtered);

        // Summary
        OverallSummary summary = buildStaffSummary(filtered);

        // Pagination
        List<StaffPerformanceDTO> pageData =
                paginate(filtered, page, pageSize);

        return new PagedResponse<>(
                fromDate.toString(),
                toDate.toString(),
                location == null ? "ALL" : location.toUpperCase(),
                page,
                pageSize,
                filtered.size(),
                summary,
                pageData);
    }
    */
/*public PagedResponse<StaffPerformanceDTO> getLowPerformingStaff(
            LocalDate fromDate, LocalDate toDate,
            String location, String clientCode,
            int page, int pageSize) {

        List<StaffPerformanceDTO> all = buildPerformanceList(fromDate, toDate, location, clientCode);

        // Sort: lowest score first → tie-break by name
        // ✅ No OutSource exclusion here — low list shows everyone
        all.sort(Comparator
                .comparingDouble(StaffPerformanceDTO::getPerformanceScore)
                .thenComparing(StaffPerformanceDTO::getName,
                        Comparator.nullsLast(String::compareToIgnoreCase)));

        assignRanks(all);

        OverallSummary summary = buildStaffSummary(all);

        List<StaffPerformanceDTO> pageData = paginate(all, page, pageSize);

        return new PagedResponse<>(
                fromDate.toString(), toDate.toString(),
                location == null ? "ALL" : location.toUpperCase(),
                page, pageSize, all.size(), summary, pageData);
    }
*//*

    // ======================================================================
    //  3. ROLE COMPLIANCE  (paginated, avgPerformanceScore fixed)
    // ======================================================================

    */
/**
     * @param fromDate   window start
     * @param toDate     window end
     * @param location   optional filter
     * @param clientCode optional client filter
     * @param page       1-based page number
     * @param pageSize   records per page
     *//*

    public PagedResponse<RoleComplianceDTO> getRoleCompliance(
            LocalDate fromDate, LocalDate toDate,
            String location, String clientCode,
            int page, int pageSize) {

        List<StaffPerformanceDTO> all = buildPerformanceList(fromDate, toDate, location, clientCode);

        // Group by normalized designation
        Map<String, List<StaffPerformanceDTO>> byDesig = all.stream()
                .collect(Collectors.groupingBy(
                        d -> d.getDesignation() == null || d.getDesignation().isBlank()
                                ? "UNKNOWN"
                                : summaryService.normalizeDesignation(d.getDesignation()),
                        LinkedHashMap::new,
                        Collectors.toList()));

        List<RoleComplianceDTO> roles = new ArrayList<>();
        for (Map.Entry<String, List<StaffPerformanceDTO>> entry : byDesig.entrySet()) {
            String desig = entry.getKey();
            List<StaffPerformanceDTO> group = entry.getValue();

            int total     = group.size();
            int compliant = (int) group.stream()
                    .filter(d -> d.getPerformanceScore() >= COMPLIANCE_THRESHOLD)
                    .count();

            // ✅ FIX: avgPerformanceScore rounded at DTO level → no scientific notation
            double avgScore = group.stream()
                    .mapToDouble(StaffPerformanceDTO::getPerformanceScore)
                    .average()
                    .orElse(0.0);

            long intervalMin = summaryService.getIntervalMinutesForDesignation(
                    desig, toDate != null ? toDate : LocalDate.now());

            roles.add(new RoleComplianceDTO(desig, total, compliant, avgScore, intervalMin));
        }



        // Sort: highest employee count first → tie-break by compliancePercent DESC → then designation
        // ✅ CORRECT — each comparator reversed independently
        roles.sort(
                Comparator.comparingInt(RoleComplianceDTO::getTotalEmployees).reversed()
                        .thenComparing(
                                Comparator.comparingDouble(RoleComplianceDTO::getCompliancePercent).reversed()
                        )
                        .thenComparing(
                                Comparator.comparing(RoleComplianceDTO::getDesignation,
                                        Comparator.nullsLast(String::compareToIgnoreCase))
                        )
        );

        // Sort: highest compliance first → tie-break by designation
      */
/*  roles.sort(Comparator
                .comparingDouble(RoleComplianceDTO::getCompliancePercent).reversed()
                .thenComparing(RoleComplianceDTO::getDesignation,
                        Comparator.nullsLast(String::compareToIgnoreCase)));*//*


        // Build overall summary for frontend header
        OverallSummary summary = buildComplianceSummary(roles);

        List<RoleComplianceDTO> pageData = paginate(roles, page, pageSize);

        return new PagedResponse<>(
                fromDate.toString(), toDate.toString(),
                location == null ? "ALL" : location.toUpperCase(),
                page, pageSize, roles.size(), summary, pageData);
    }

    // ======================================================================
    //  CORE  –  Build per-employee performance list
    // ======================================================================

    private List<StaffPerformanceDTO> buildPerformanceList(
            LocalDate fromDate, LocalDate toDate,
            String location, String clientCode) {

        if (fromDate == null) fromDate = LocalDate.now().minusDays(30);
        if (toDate   == null) toDate   = LocalDate.now();

        int totalDays = (int) ChronoUnit.DAYS.between(fromDate, toDate) + 1;

        // ---- a) Active roster from NameMapping ----
        List<Object[]> rosterRows = performanceRepository.fetchActiveRoster(clientCode, location);

        // empNo → [name, designation, location]
        Map<String, String[]> rosterMap = new LinkedHashMap<>();
        for (Object[] r : rosterRows) {
            String empNo = r[0] == null ? null : r[0].toString().trim();
            if (empNo == null || empNo.isBlank()) continue;
            rosterMap.put(empNo, new String[]{
                    r[1] == null ? "" : r[1].toString().trim(),
                    r[2] == null ? "" : r[2].toString().trim(),
                    r[3] == null ? "" : r[3].toString().trim()
            });
        }

        // ---- b) Raw swipes from Main ----
        List<Object[]> rawSwipes = performanceRepository.fetchRawSwipesForDateRange(
                fromDate, toDate, location, clientCode);

        // Group by employee
        Map<String, List<Object[]>> swipesByEmp = new LinkedHashMap<>();
        for (Object[] row : rawSwipes) {
            String empNo = row[0] == null ? null : row[0].toString().trim();
            if (empNo == null || empNo.isBlank()) continue;

            // Enrich roster with swipe-side metadata if not already present
            rosterMap.computeIfAbsent(empNo, k -> new String[]{
                    row[1] == null ? "" : row[1].toString().trim(),
                    row[2] == null ? "" : row[2].toString().trim(),
                    row[3] == null ? "" : row[3].toString().trim()
            });

            swipesByEmp.computeIfAbsent(empNo, k -> new ArrayList<>()).add(row);
        }

        // ---- c) Per-employee calculation ----
        List<StaffPerformanceDTO> results = new ArrayList<>();

        for (Map.Entry<String, String[]> entry : rosterMap.entrySet()) {
            String   empNo    = entry.getKey();
            String[] meta     = entry.getValue();
            String   name     = meta[0];
            String   rawDesig = meta[1];
            String   empLoc   = meta[2];

            String normDesig      = summaryService.normalizeDesignation(rawDesig);
            long   intervalMinutes = Math.max(1,
                    summaryService.getIntervalMinutesForDesignation(normDesig, toDate));

            List<Object[]> empRows = swipesByEmp.getOrDefault(empNo, Collections.emptyList());

            Set<LocalDate>                  presentDaySet = new HashSet<>();
            Map<LocalDate, List<LocalTime>> timesByDay    = new TreeMap<>();

            for (Object[] row : empRows) {
                LocalDate rowDate = parseLocalDate(row[4]);
                LocalTime rowTime = parseLocalTime(row[5]);
                if (rowDate == null || rowTime == null) continue;
                presentDaySet.add(rowDate);
                timesByDay.computeIfAbsent(rowDate, k -> new ArrayList<>()).add(rowTime);
            }

            timesByDay.values().forEach(Collections::sort);

            long actualPunch   = 0;
            long expectedPunch = 0;

            for (LocalDate day : allDaysInRange(fromDate, toDate)) {
                expectedPunch += computeExpectedForDay(intervalMinutes);

                List<LocalTime> dayTimes = timesByDay.getOrDefault(day, Collections.emptyList());
                if (dayTimes.isEmpty()) continue;

                List<LocalTime> debounced = debounce(dayTimes);
                actualPunch += bucket(debounced, intervalMinutes);
            }

            results.add(new StaffPerformanceDTO(
                    empNo, name, rawDesig, empLoc,
                    presentDaySet.size(), totalDays,
                    actualPunch, expectedPunch));
        }

        return results;
    }

    // ======================================================================
    //  SUMMARY BUILDERS  (for frontend header totals)
    // ======================================================================

    */
/**
     * Builds OverallSummary from the FULL (pre-pagination) staff list.
     * Used by both top and low APIs.
     *//*

    private OverallSummary buildStaffSummary(List<StaffPerformanceDTO> all) {
        OverallSummary s = new OverallSummary();
        s.setTotalEmployees(all.size());
        s.setActiveEmployees(all.stream().filter(d -> d.getActualPunch() > 0).count());
        s.setAbsentEmployees(all.stream().filter(d -> d.getActualPunch() == 0).count());

        double avg = all.stream()
                .mapToDouble(StaffPerformanceDTO::getPerformanceScore)
                .average().orElse(0.0);
        s.setAvgPerformanceScore(avg); // setter rounds internally

        // compliance totals (using same 50% threshold)
        long compliant    = all.stream()
                .filter(d -> d.getPerformanceScore() >= COMPLIANCE_THRESHOLD).count();
        long nonCompliant = all.size() - compliant;
        s.setTotalCompliant(compliant);
        s.setTotalNonCompliant(nonCompliant);
        s.setOverallCompliancePercent(
                all.isEmpty() ? 0.0 : (compliant * 100.0) / all.size());

        return s;
    }

    */
/**
     * Builds OverallSummary from the FULL (pre-pagination) compliance list.
     * Used by the compliance API.
     *//*

    private OverallSummary buildComplianceSummary(List<RoleComplianceDTO> roles) {
        OverallSummary s = new OverallSummary();

        long total       = roles.stream().mapToLong(RoleComplianceDTO::getTotalEmployees).sum();
        long compliant   = roles.stream().mapToLong(RoleComplianceDTO::getCompliantEmployees).sum();
        long nonCompliant= roles.stream().mapToLong(RoleComplianceDTO::getNonCompliantEmployees).sum();

        s.setTotalEmployees(total);
        s.setTotalCompliant(compliant);
        s.setTotalNonCompliant(nonCompliant);
        s.setOverallCompliancePercent(total > 0 ? (compliant * 100.0) / total : 0.0);

        double avgScore = roles.stream()
                .mapToDouble(RoleComplianceDTO::getAvgPerformanceScore)
                .average().orElse(0.0);
        s.setAvgPerformanceScore(avgScore);

        // active = totalCompliant for compliance context
        s.setActiveEmployees(compliant);
        s.setAbsentEmployees(nonCompliant);

        return s;
    }

    // ======================================================================
    //  PRIVATE HELPERS
    // ======================================================================

    */
/** True when designation is an Out Source variant. *//*

    private boolean isOutSource(String designation) {
        if (designation == null || designation.isBlank()) return false;
        String norm = summaryService.normalizeDesignation(designation);
        return EXCLUDED_FROM_TOP.contains(norm);
    }

    */
/** Expected punches for one calendar day. *//*

    private long computeExpectedForDay(long intervalMinutes) {
        if (intervalMinutes >= 1440) return 1L;
        long shiftMinutes = DEFAULT_SHIFT_HOURS * 60L;
        return (long) Math.ceil(shiftMinutes / (double) intervalMinutes);
    }

    */
/** Remove bounces: reads within DEBOUNCE_SECONDS of the previous kept read. *//*

    private List<LocalTime> debounce(List<LocalTime> sorted) {
        List<LocalTime> out  = new ArrayList<>();
        LocalTime       last = null;
        for (LocalTime t : sorted) {
            if (last == null) { last = t; out.add(t); continue; }
            if (Duration.between(last, t).getSeconds() >= DEBOUNCE_SECONDS) {
                last = t;
                out.add(t);
            }
        }
        return out;
    }

    */
/** Bucket times into intervalMinute windows; count distinct buckets hit. *//*

    private long bucket(List<LocalTime> sorted, long intervalMinutes) {
        if (sorted.isEmpty()) return 0;
        Set<Long> buckets = new HashSet<>();
        for (LocalTime t : sorted) {
            long minuteOfDay = t.getHour() * 60L + t.getMinute();
            buckets.add(minuteOfDay / intervalMinutes);
        }
        return buckets.size();
    }

    */
/** All dates from [from, to] inclusive. *//*

    private List<LocalDate> allDaysInRange(LocalDate from, LocalDate to) {
        List<LocalDate> days = new ArrayList<>();
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) days.add(d);
        return days;
    }

    */
/** Slice a list for the given 1-based page. *//*

    private <T> List<T> paginate(List<T> all, int page, int pageSize) {
        if (pageSize <= 0) return all;                      // pageSize=0 → return all
        int from = Math.max(0, (page - 1) * pageSize);
        int to   = Math.min(all.size(), from + pageSize);
        if (from >= all.size()) return Collections.emptyList();
        return all.subList(from, to);
    }

    */
/** Assign sequential rank numbers to an already-sorted list. *//*

    private void assignRanks(List<StaffPerformanceDTO> list) {
        for (int i = 0; i < list.size(); i++) list.get(i).setRank(i + 1);
    }

    // ---- type-safe parsers -------------------------------------------------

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
}

*/




















/*

import com.tamsen.rfidreport.dto.RoleComplianceDTO;
import com.tamsen.rfidreport.dto.StaffPerformanceDTO;
import com.tamsen.rfidreport.repository.PerformanceRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

*/
/**
 * PerformanceService
 * ==================
 * Computes Top Performing Staff, Low Performing Staff, and
 * Staff Role-Based Compliance analytics.
 *
 * Design rule: ALL business logic lives here.
 * The repository only fetches raw rows — no aggregation queries.
 *
 * Algorithm (mirrors getRoomSummaryForEmployeeShiftAware logic):
 *  1. Fetch raw swipe rows from Main for the date window.
 *  2. Per employee, deduplicate & bucket swipes into interval windows
 *     (using the same swipeFrequency map from SummaryService).
 *  3. Count actualPunch (bucketed) vs expectedPunch (derived from designation
 *     interval and shift hours).
 *  4. Compute performanceScore = min(100, actualPunch * 100 / expectedPunch).
 *  5. Rank / slice for top / low performer lists.
 *  6. For compliance: group by designation and apply a threshold.
 *//*

@Service
public class PerformanceService {

    private static final Logger log = LoggerFactory.getLogger(PerformanceService.class);

    // ---------- tunables ----------
    */
/** Seconds between two reads that we treat as the same event (bounce filter). *//*

    private static final long DEBOUNCE_SECONDS = 30L;

    */
/**
     * Shift hours used when calculating expected punches for shift-based designations.
     * Mirrors SummaryService.defaultShiftStartHour; 8-hour shift is the default.
     *//*

    private static final int DEFAULT_SHIFT_HOURS = 8;

    */
/**
     * An employee is "compliant" when their performance score meets or exceeds this %.
     *//*

    private static final double COMPLIANCE_THRESHOLD_PERCENT = 50.0;

    // ---------- dependencies ----------
    @Autowired
    private PerformanceRepository performanceRepository;

    @Autowired
    private SummaryService summaryService;   // reuse interval / designation helpers

    // ======================================================================
    //  PUBLIC API – Top Performing Staff
    // ======================================================================

    */
/**
     * Returns employees ranked by performance score (highest first).
     *
     * @param fromDate   start of window (inclusive)
     * @param toDate     end   of window (inclusive)
     * @param location   optional location filter
     * @param clientCode optional client filter
     * @param topN       maximum number of results (0 = all)
     *//*

    public List<StaffPerformanceDTO> getTopPerformingStaff(LocalDate fromDate,
                                                           LocalDate toDate,
                                                           String location,
                                                           String clientCode,
                                                           int topN) {
        List<StaffPerformanceDTO> all = buildPerformanceList(fromDate, toDate, location, clientCode);

        // Sort: highest score first; tie-break by name
        all.sort(Comparator
                .comparingDouble(StaffPerformanceDTO::getPerformanceScore).reversed()
                .thenComparing(StaffPerformanceDTO::getName));

        List<StaffPerformanceDTO> result = topN > 0 ? all.stream().limit(topN).collect(Collectors.toList()) : all;
        assignRanks(result);
        return result;
    }

    // ======================================================================
    //  PUBLIC API – Low Performing Staff
    // ======================================================================

    */
/**
     * Returns employees ranked by performance score (lowest first).
     *
     * @param fromDate   start of window (inclusive)
     * @param toDate     end   of window (inclusive)
     * @param location   optional location filter
     * @param clientCode optional client filter
     * @param topN       maximum number of results (0 = all)
     *//*

    public List<StaffPerformanceDTO> getLowPerformingStaff(LocalDate fromDate,
                                                           LocalDate toDate,
                                                           String location,
                                                           String clientCode,
                                                           int topN) {
        List<StaffPerformanceDTO> all = buildPerformanceList(fromDate, toDate, location, clientCode);

        // Sort: lowest score first; tie-break by name
        all.sort(Comparator
                .comparingDouble(StaffPerformanceDTO::getPerformanceScore)
                .thenComparing(StaffPerformanceDTO::getName));

        List<StaffPerformanceDTO> result = topN > 0 ? all.stream().limit(topN).collect(Collectors.toList()) : all;
        assignRanks(result);
        return result;
    }

    // ======================================================================
    //  PUBLIC API – Staff Role-Based Compliance
    // ======================================================================

    */
/**
     * Groups all active employees by designation and computes compliance metrics.
     *
     * @param fromDate   start of window
     * @param toDate     end   of window
     * @param location   optional filter
     * @param clientCode optional filter
     * @return list of per-designation compliance DTOs, sorted by compliancePercent desc
     *//*

    public List<RoleComplianceDTO> getRoleCompliance(LocalDate fromDate,
                                                     LocalDate toDate,
                                                     String location,
                                                     String clientCode) {

        // Step 1: build full performance list (includes zero-punch employees from roster)
        List<StaffPerformanceDTO> all = buildPerformanceList(fromDate, toDate, location, clientCode);

        // Step 2: group by designation
        Map<String, List<StaffPerformanceDTO>> byDesignation = all.stream()
                .collect(Collectors.groupingBy(
                        dto -> dto.getDesignation() == null || dto.getDesignation().isBlank()
                                ? "UNKNOWN"
                                : summaryService.normalizeDesignation(dto.getDesignation()),
                        LinkedHashMap::new,
                        Collectors.toList()));

        // Step 3: compute compliance per designation
        List<RoleComplianceDTO> result = new ArrayList<>();
        for (Map.Entry<String, List<StaffPerformanceDTO>> entry : byDesignation.entrySet()) {
            String desig = entry.getKey();
            List<StaffPerformanceDTO> group = entry.getValue();

            int total = group.size();

            // compliant = score >= threshold
            int compliant = (int) group.stream()
                    .filter(d -> d.getPerformanceScore() >= COMPLIANCE_THRESHOLD_PERCENT)
                    .count();

            double avgScore = group.stream()
                    .mapToDouble(StaffPerformanceDTO::getPerformanceScore)
                    .average()
                    .orElse(0.0);

            long intervalMin = summaryService.getIntervalMinutesForDesignation(desig,
                    toDate != null ? toDate : LocalDate.now());

            result.add(new RoleComplianceDTO(desig, total, compliant, avgScore, intervalMin));
        }

        // Sort: highest compliance first, then by designation name
        result.sort(Comparator
                .comparingDouble(RoleComplianceDTO::getCompliancePercent).reversed()
                .thenComparing(RoleComplianceDTO::getDesignation));

        return result;
    }

    // ======================================================================
    //  CORE – Build per-employee performance list
    // ======================================================================

    */
/**
     * Central method shared by top, low, and compliance APIs.
     *
     * Steps:
     *  a) Fetch full active roster (NameMapping) → ensures zero-punch staff appear.
     *  b) Fetch all raw swipes for the window (Main table).
     *  c) Group swipes by employee.
     *  d) For each employee compute actualPunch and expectedPunch using the
     *     same bucketing algorithm as SummaryService.buildSummaryForEmployee.
     *  e) Build StaffPerformanceDTO per employee.
     *//*

    private List<StaffPerformanceDTO> buildPerformanceList(LocalDate fromDate,
                                                           LocalDate toDate,
                                                           String location,
                                                           String clientCode) {
        if (fromDate == null) fromDate = LocalDate.now().minusDays(30);
        if (toDate   == null) toDate   = LocalDate.now();

        int totalDays = (int) ChronoUnit.DAYS.between(fromDate, toDate) + 1;

        // ---- a) Active roster --------------------------------------------------
        List<Object[]> rosterRows = performanceRepository.fetchActiveRoster(clientCode, location);

        // Build employee meta map: empNo -> [name, designation, location]
        Map<String, String[]> rosterMap = new LinkedHashMap<>();
        for (Object[] r : rosterRows) {
            String empNo = r[0] == null ? null : r[0].toString().trim();
            if (empNo == null || empNo.isBlank()) continue;
            rosterMap.put(empNo, new String[]{
                    r[1] == null ? "" : r[1].toString().trim(),   // name
                    r[2] == null ? "" : r[2].toString().trim(),   // designation
                    r[3] == null ? "" : r[3].toString().trim()    // location
            });
        }

        // ---- b) Raw swipes -----------------------------------------------------
        List<Object[]> rawSwipes = performanceRepository.fetchRawSwipesForDateRange(
                fromDate, toDate, location, clientCode);

        // ---- c) Group swipes by employee: empNo -> list of (date, time, tower) -
        //  raw row layout: [0]=employee_no, [1]=name, [2]=designation,
        //                  [3]=location,   [4]=date, [5]=time_from_device, [6]=tower
        Map<String, List<Object[]>> swipesByEmp = new LinkedHashMap<>();

        for (Object[] row : rawSwipes) {
            String empNo = row[0] == null ? null : row[0].toString().trim();
            if (empNo == null || empNo.isBlank()) continue;

            // Also enrich roster map with swipe-sourced metadata (if not already present)
            rosterMap.computeIfAbsent(empNo, k -> new String[]{
                    row[1] == null ? "" : row[1].toString().trim(),
                    row[2] == null ? "" : row[2].toString().trim(),
                    row[3] == null ? "" : row[3].toString().trim()
            });

            swipesByEmp.computeIfAbsent(empNo, k -> new ArrayList<>()).add(row);
        }

        // ---- d) Per-employee punch calculation ---------------------------------
        List<StaffPerformanceDTO> results = new ArrayList<>();

        for (Map.Entry<String, String[]> entry : rosterMap.entrySet()) {
            String empNo    = entry.getKey();
            String[] meta   = entry.getValue();
            String name     = meta[0];
            String rawDesig = meta[1];
            String empLoc   = meta[2];

            String normDesig    = summaryService.normalizeDesignation(rawDesig);
            long intervalMinutes = summaryService.getIntervalMinutesForDesignation(normDesig, toDate);
            intervalMinutes      = Math.max(1, intervalMinutes);

            List<Object[]> empRows = swipesByEmp.getOrDefault(empNo, Collections.emptyList());

            // Collect (date, time) pairs and count distinct present days
            Set<LocalDate> presentDaySet  = new HashSet<>();
            // Map: date -> sorted list of LocalTime (for bucketing per-day)
            Map<LocalDate, List<LocalTime>> timesByDay = new TreeMap<>();

            for (Object[] row : empRows) {
                LocalDate rowDate = parseLocalDate(row[4]);
                LocalTime rowTime = parseLocalTime(row[5]);
                if (rowDate == null || rowTime == null) continue;

                presentDaySet.add(rowDate);
                timesByDay.computeIfAbsent(rowDate, k -> new ArrayList<>()).add(rowTime);
            }

            // Sort times per day
            timesByDay.values().forEach(Collections::sort);

            // Compute actual punches across all days via bucketing
            long actualPunch   = 0;
            long expectedPunch = 0;

            for (LocalDate day : allDaysInRange(fromDate, toDate)) {
                long dayExpected = computeExpectedPunchesForDay(intervalMinutes);
                expectedPunch += dayExpected;

                List<LocalTime> dayTimes = timesByDay.getOrDefault(day, Collections.emptyList());
                if (dayTimes.isEmpty()) continue; // employee absent this day

                // Debounce then bucket
                List<LocalTime> debounced = debounce(dayTimes, DEBOUNCE_SECONDS);
                long dayActual = bucket(debounced, intervalMinutes);
                actualPunch += dayActual;
            }

            int presentDays = presentDaySet.size();

            StaffPerformanceDTO dto = new StaffPerformanceDTO(
                    empNo, name, rawDesig, empLoc,
                    presentDays, totalDays,
                    actualPunch, expectedPunch);

            results.add(dto);
        }

        return results;
    }

    // ======================================================================
    //  PRIVATE HELPERS
    // ======================================================================

    */
/**
     * Expected punches for one day given designation interval.
     *
     * Mirrors SummaryService logic:
     *  - 24-hour interval (coverage role) → 1 expected punch per day
     *  - Otherwise → ceil(shiftMinutes / intervalMinutes)
     *//*

    private long computeExpectedPunchesForDay(long intervalMinutes) {
        if (intervalMinutes >= 1440) return 1L;                         // once-a-day coverage role
        long shiftMinutes = DEFAULT_SHIFT_HOURS * 60L;
        return (long) Math.ceil(shiftMinutes / (double) intervalMinutes);
    }

    */
/**
     * Remove bounces: two consecutive reads within DEBOUNCE_SECONDS are collapsed.
     *//*

    private List<LocalTime> debounce(List<LocalTime> sorted, long debounceSeconds) {
        List<LocalTime> out = new ArrayList<>();
        LocalTime last = null;
        for (LocalTime t : sorted) {
            if (last == null) { last = t; out.add(t); continue; }
            long diff = Duration.between(last, t).getSeconds();
            if (diff < debounceSeconds) continue;
            last = t;
            out.add(t);
        }
        return out;
    }

    */
/**
     * Bucket a sorted list of times into intervalMinute windows and
     * return the number of distinct windows hit (= actual valid punches).
     *//*

    private long bucket(List<LocalTime> sorted, long intervalMinutes) {
        if (sorted.isEmpty()) return 0;
        Set<Long> buckets = new HashSet<>();
        for (LocalTime t : sorted) {
            long minuteOfDay = t.getHour() * 60L + t.getMinute();
            long bucketKey   = minuteOfDay / intervalMinutes;
            buckets.add(bucketKey);
        }
        return buckets.size();
    }

    */
/** Enumerate every LocalDate in [from, to] inclusive. *//*

    private List<LocalDate> allDaysInRange(LocalDate from, LocalDate to) {
        List<LocalDate> days = new ArrayList<>();
        LocalDate d = from;
        while (!d.isAfter(to)) {
            days.add(d);
            d = d.plusDays(1);
        }
        return days;
    }

    */
/** Assign sequential rank numbers to an already-sorted list. *//*

    private void assignRanks(List<StaffPerformanceDTO> list) {
        for (int i = 0; i < list.size(); i++) {
            list.get(i).setRank(i + 1);
        }
    }

    // ---- type-safe parsers -------------------------------------------------

    private LocalDate parseLocalDate(Object o) {
        if (o == null) return null;
        try {
            if (o instanceof java.sql.Date)  return ((java.sql.Date) o).toLocalDate();
            if (o instanceof java.util.Date) return ((java.util.Date) o).toInstant()
                    .atZone(java.time.ZoneId.systemDefault()).toLocalDate();
            if (o instanceof LocalDate)      return (LocalDate) o;
            return LocalDate.parse(o.toString().trim());
        } catch (Exception ex) {
            log.debug("parseLocalDate failed for: {}", o);
            return null;
        }
    }

    private LocalTime parseLocalTime(Object o) {
        if (o == null) return null;
        try {
            if (o instanceof java.sql.Time)      return ((java.sql.Time) o).toLocalTime();
            if (o instanceof java.sql.Timestamp) return ((java.sql.Timestamp) o).toLocalDateTime().toLocalTime();
            if (o instanceof LocalTime)          return (LocalTime) o;
            String s = o.toString().trim();
            // "HH:mm:ss" or "HH:mm:ss.0"
            if (s.contains(".")) s = s.substring(0, s.indexOf('.'));
            return LocalTime.parse(s);
        } catch (Exception ex) {
            log.debug("parseLocalTime failed for: {}", o);
            return null;
        }
    }
}*/
