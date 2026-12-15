package com.tamsen.rfidreport.service;
import com.tamsen.rfidreport.dto.DesignationRoomSummary;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import java.sql.Time;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * ============================================================================
 * NEW, STANDALONE service — used only by WellnessCoordinatorReportScheduler
 * and WellnessCoordinatorReportController. Does NOT touch SummaryService.java
 * or EmployeeSwipeRepository.java.
 *
 * WHY THIS EXISTS (bug fix over the first version):
 *   The original approach used repository.findDesignationRoomSummary(), which
 *   reads ONLY the `Main` (swipe) table. An employee who never punched on the
 *   report date simply has NO row in `Main` for that date, so they never
 *   appeared in the PDF at all.
 *
 *   The correct approach (confirmed against the phpMyAdmin query you tested)
 *   is to start from the MASTER ROSTER — the `NameMapping` table, which has
 *   every employee assigned to "Executive - Wellness Coordinator" — and
 *   LEFT JOIN it with `Main` to find their punches, if any. Employees with
 *   zero punches still appear, with punchCount = 0 -> PDF shows "Not Visited".
 * ============================================================================
 */
@Service
public class WellnessCoordinatorReportService {

    private static final Logger logger = LoggerFactory.getLogger(WellnessCoordinatorReportService.class);
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final JdbcTemplate jdbcTemplate;
    private final SummaryService summaryService;

    @Value("${wellness.report.designation:Executive - Wellness Coordinator}")
    private String designationName;

    public WellnessCoordinatorReportService(JdbcTemplate jdbcTemplate, SummaryService summaryService) {
        this.jdbcTemplate = jdbcTemplate;
        this.summaryService = summaryService;
    }

    /**
     * Builds the FULL consolidated report: every employee in NameMapping whose
     * designation = "Executive - Wellness Coordinator", across ALL locations,
     * whether they punched or not.
     *
     * One row per (employee + room) they actually visited. Employees with
     * zero visits in the date range get exactly ONE row with punchCount = 0,
     * roomNumber blank -> PdfReportGenerator renders that as "Not Visited".
     */
    public List<DesignationRoomSummary> buildConsolidatedReport(LocalDate start, LocalDate end) {
        return buildConsolidatedReport(start, end, null);
    }

    public List<DesignationRoomSummary> buildConsolidatedReport(LocalDate start, LocalDate end,
                                                                String clientCode) {

        // LEFT JOIN: NameMapping (master roster) is the driving table, Main is optional.
        // Employees with no Main rows in range still produce exactly one row
        // (COUNT(m.employee_no) = 0 because LEFT JOIN gives NULLs for m.* columns).
        String sql =
                "SELECT " +
                        "  n.employee_number AS employeeId, " +
                        "  n.name AS employeeName, " +
                        "  n.Location AS assignedLocation, " +
                        "  COALESCE(NULLIF(TRIM(m.room_number), ''), NULLIF(TRIM(m.location), '')) AS roomNumber, " +
                        "  TRIM(UPPER(m.tower)) AS tower, " +
                        "  COALESCE(m.location, n.Location) AS effectiveLocation, " +
                        "  COUNT(m.employee_no) AS punchCount, " +
                        "  MIN(m.time_from_device) AS firstPunch, " +
                        "  MAX(m.time_from_device) AS lastPunch " +
                        "FROM NameMapping n " +
                        "LEFT JOIN Main m " +
                        "       ON m.employee_no = n.employee_number " +
                        "      AND m.client_code = n.client_code " +
                        "      AND m.date BETWEEN ? AND ? " +
                        "WHERE TRIM(n.designation) = ? " +
                        "  AND (? IS NULL OR ? = '' OR n.client_code = ?) " +
                        "GROUP BY n.employee_number, n.name, n.Location, roomNumber, tower, effectiveLocation " +
                        "ORDER BY n.Location, n.employee_number, roomNumber";

        List<Map<String, Object>> rawRows;
        try {
            rawRows = jdbcTemplate.queryForList(sql,
                    java.sql.Date.valueOf(start), java.sql.Date.valueOf(end), designationName,
                    clientCode, clientCode, clientCode);
        } catch (Exception ex) {
            logger.error("❌ Error fetching consolidated wellness coordinator roster: {}", ex.getMessage(), ex);
            return Collections.emptyList();
        }

        if (rawRows.isEmpty()) {
            logger.info("ℹ️ No employees found in NameMapping for designation='{}'", designationName);
            return Collections.emptyList();
        }

        // Expected visits: same logic as buildDesignationRoomSummaries — reuse
        // the untouched, already-working interval resolution from SummaryService.
        long intervalMinutes = summaryService.getIntervalMinutesForDesignation(designationName, start);
        long spanMinutes = Math.max(1, ChronoUnit.MINUTES.between(
                start.atStartOfDay(), end.plusDays(1).atStartOfDay()));
        long expected = Math.max(1, spanMinutes / Math.max(1, intervalMinutes));

        List<DesignationRoomSummary> result = new ArrayList<>();
        int sNo = 1;

        for (Map<String, Object> r : rawRows) {
            String employeeId = str(r.get("employeeId"));
            String employeeName = str(r.get("employeeName"));
            String roomNumber = str(r.get("roomNumber"));
            String tower = str(r.get("tower"));
            String location = str(r.get("effectiveLocation"));
            long punchCount = num(r.get("punchCount"));
            String firstPunch = formatTime(r.get("firstPunch"));
            String lastPunch = formatTime(r.get("lastPunch"));

            long missing = Math.max(0, expected - punchCount);

            DesignationRoomSummary row = new DesignationRoomSummary();
            row.setsNo(sNo++);
            row.setDesignation(designationName);
            row.setEmployeeId(employeeId);
            row.setEmployeeName(employeeName);
            row.setRoomNumber(roomNumber == null || roomNumber.isBlank() ? "-" : roomNumber);
            row.setTower(tower == null ? "" : tower);
            row.setLocation(location == null ? "" : location);
            row.setPunchCount(punchCount);
            row.setFirstPunch(firstPunch);
            row.setLastPunch(lastPunch);
            row.setIntervalMinutes(intervalMinutes);
            row.setExpectedPunch(expected);
            row.setMissingPunch(missing);

            result.add(row);
        }

        logger.info("✅ Consolidated wellness coordinator report built: {} row(s) (employees + rooms combined)",
                result.size());
        return result;
    }

    // ---------------- helpers ----------------

    private String str(Object o) {
        return o == null ? "" : o.toString().trim();
    }

    private long num(Object o) {
        if (o == null) return 0L;
        if (o instanceof Number) return ((Number) o).longValue();
        try {
            return Long.parseLong(o.toString());
        } catch (Exception ex) {
            return 0L;
        }
    }

    private String formatTime(Object o) {
        if (o == null) return "";
        try {
            if (o instanceof Time) return ((Time) o).toLocalTime().format(TIME_FMT);
            if (o instanceof Timestamp) return ((Timestamp) o).toLocalDateTime().toLocalTime().format(TIME_FMT);
            return o.toString();
        } catch (Exception ex) {
            return o.toString();
        }
    }
}
