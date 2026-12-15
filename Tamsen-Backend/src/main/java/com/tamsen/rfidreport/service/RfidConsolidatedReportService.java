package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.dto.RoomPunchSummary;
import com.tamsen.rfidreport.model.DesignationIntervalRules;
import com.tamsen.rfidreport.repository.DesignationIntervalRulesRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class RfidConsolidatedReportService {

    private static final Logger logger = LoggerFactory.getLogger(RfidConsolidatedReportService.class);

    private final JdbcTemplate jdbcTemplate;
    private final SummaryService summaryService;
    private final DesignationIntervalRulesRepository rulesRepo;

    @Value("${rfid.consolidated.shiftHours:12}")
    private int shiftHours;

    @Value("${rfid.consolidated.dayStartHour:6}")
    private int dayStartHour;

    @Value("${rfid.consolidated.nightStartHour:20}")
    private int nightStartHour;

    @Value("${rfid.consolidated.activeDays:14}")
    private int activeDays;

    @Value("${rfid.consolidated.punchBasis:ACTUAL}")
    private String punchBasis;

    @Value("${rfid.consolidated.excludeDesignations:}")
    private String excludeDesignationsCsv;

    /** ஒரு வரிக்கு எத்தனை room. */
    @Value("${rfid.consolidated.roomsPerLine:5}")
    private int roomsPerLine;

    public RfidConsolidatedReportService(JdbcTemplate jdbcTemplate,
                                         SummaryService summaryService,
                                         DesignationIntervalRulesRepository rulesRepo) {
        this.jdbcTemplate = jdbcTemplate;
        this.summaryService = summaryService;
        this.rulesRepo = rulesRepo;
    }

    private static class Agg {
        String clientCode = "";
        String empNo = "";
        String name = "";
        String dept = "";
        String location = "";
        long allPunch;
        long actualPunch;
        long expected;
        Set<LocalDate> daysPresent = new HashSet<>();
        TreeSet<String> rooms = new TreeSet<>();
    }

    public List<com.tamsen.rfidreport.dto.RfidConsolidatedRow> build(LocalDate start, LocalDate end, String clientCode) {

        if (end.isBefore(start)) { LocalDate t = start; start = end; end = t; }
        if (ChronoUnit.DAYS.between(start, end) > 31) end = start.plusDays(31);
        final long totalDays = ChronoUnit.DAYS.between(start, end) + 1;

        Set<String> excluded = new HashSet<>();
        if (excludeDesignationsCsv != null && !excludeDesignationsCsv.isBlank()) {
            for (String s : excludeDesignationsCsv.split(",")) {
                if (!s.isBlank()) excluded.add(s.trim().toUpperCase(Locale.ROOT));
            }
        }

        Map<String, Agg> acc = new LinkedHashMap<>();

        // 1) Period-ல் punch உள்ள client + location
        List<Map<String, Object>> pairs;
        try {
            pairs = jdbcTemplate.queryForList(
                    "SELECT DISTINCT client_code AS clientCode, UPPER(TRIM(location)) AS loc " +
                            "FROM Main " +
                            "WHERE date BETWEEN ? AND ? " +
                            "  AND location IS NOT NULL AND TRIM(location) <> '' " +
                            "  AND (? IS NULL OR ? = '' OR client_code = ?)",
                    java.sql.Date.valueOf(start), java.sql.Date.valueOf(end),
                    clientCode, clientCode, clientCode);
        } catch (Exception ex) {
            logger.error("❌ RFID consolidated: location lookup failed: {}", ex.getMessage(), ex);
            return Collections.emptyList();
        }

        // 2) PDF உருவாக்கும் அதே method
        for (Map<String, Object> p : pairs) {
            String cc = p.get("clientCode") == null ? null : p.get("clientCode").toString();
            String loc = p.get("loc") == null ? null : p.get("loc").toString();
            if (loc == null || loc.isBlank()) continue;

            for (LocalDate day = start; !day.isAfter(end); day = day.plusDays(1)) {
                List<RoomPunchSummary> list;
                try {
                    list = summaryService.getRoomSummaryForEmployeeShiftAware(
                            null, day, loc, cc, shiftHours, dayStartHour, nightStartHour);
                } catch (Exception ex) {
                    logger.error("❌ RFID consolidated: room summary failed loc={} day={}: {}", loc, day, ex.getMessage(), ex);
                    continue;
                }
                if (list == null) continue;

                for (RoomPunchSummary r : list) {
                    String emp = r.getEmployeeNo();
                    if (emp == null || emp.isBlank()) continue;      // TOTAL / EXPECTED rows skip

                    String key = (cc == null ? "" : cc) + "|" + emp.trim() + "|" + loc;
                    Agg a = acc.computeIfAbsent(key, k -> new Agg());
                    a.clientCode = cc == null ? "" : cc;
                    a.empNo = emp.trim();
                    a.location = loc;
                    if (a.name.isBlank() && r.getName() != null) a.name = r.getName().trim();
                    if (a.dept.isBlank() && r.getDesignation() != null) a.dept = r.getDesignation().trim();

                   // a.allPunch += num(r.getAllPunch());
                    a.actualPunch += num(r.getActualPunch());
                    a.expected += num(r.getExpectedPunch());
                    a.daysPresent.add(day);

                    if (r.getRoomNo() != null && !r.getRoomNo().isBlank()) {
                        a.rooms.add(r.getRoomNo().trim());
                    }
                }
            }
        }

        // 3) Zero punch active employees
        Set<String> punchedEmp = new HashSet<>();
        for (Agg a : acc.values()) punchedEmp.add(a.clientCode + "|" + a.empNo);

        try {
            List<Map<String, Object>> roster = jdbcTemplate.queryForList(
                    "SELECT n.employee_number AS employeeNo, n.name AS name, " +
                            "       UPPER(TRIM(n.Location)) AS loc, TRIM(n.designation) AS dept, " +
                            "       n.client_code AS clientCode " +
                            "FROM NameMapping n " +
                            "WHERE (? IS NULL OR ? = '' OR n.client_code = ?) " +
                            "  AND EXISTS (SELECT 1 FROM Main r " +
                            "              WHERE r.employee_no = n.employee_number " +
                            "                AND r.client_code = n.client_code " +
                            "                AND r.date BETWEEN ? AND ?)",
                    clientCode, clientCode, clientCode,
                    java.sql.Date.valueOf(start.minusDays(Math.max(1, activeDays))),
                    java.sql.Date.valueOf(end));

            Set<String> seen = new HashSet<>();
            for (Map<String, Object> r : roster) {
                String emp = str(r.get("employeeNo"));
                String cc = str(r.get("clientCode"));
                if (emp.isBlank()) continue;
                String ek = cc + "|" + emp;
                if (punchedEmp.contains(ek) || !seen.add(ek)) continue;

                Agg a = new Agg();
                a.clientCode = cc;
                a.empNo = emp;
                a.name = str(r.get("name"));
                a.dept = str(r.get("dept"));
                a.location = str(r.get("loc"));
                acc.put(ek + "|ROSTER", a);
            }
        } catch (Exception ex) {
            logger.error("❌ RFID consolidated: roster query failed: {}", ex.getMessage(), ex);
        }

        // 4) Rows
        final boolean useAll = "ALL".equalsIgnoreCase(punchBasis);
        final int perLine = Math.max(1, roomsPerLine);
        List<com.tamsen.rfidreport.dto.RfidConsolidatedRow> rows = new ArrayList<>();

        for (Agg a : acc.values()) {
            if (excluded.contains(a.dept.toUpperCase(Locale.ROOT))) continue;

            long expected = a.expected;
            long missingDays = totalDays - a.daysPresent.size();
            if (missingDays > 0) expected += formulaExpected(a.dept, start) * missingDays;

            com.tamsen.rfidreport.dto.RfidConsolidatedRow row = new com.tamsen.rfidreport.dto.RfidConsolidatedRow();
            row.setEmployeeNo(a.empNo);
            row.setName(a.name);
            row.setFacility(a.location);
            row.setDept(a.dept);
            row.setRoomNo(com.tamsen.rfidreport.dto.RfidConsolidatedRow.formatRooms(a.rooms, perLine));
            row.setExpectedPunch(expected);
            row.setTotalPunch(useAll ? a.allPunch : a.actualPunch);
            rows.add(row);
        }

        rows.sort(Comparator.comparingLong(com.tamsen.rfidreport.dto.RfidConsolidatedRow::getTotalPunch)
                .thenComparing(com.tamsen.rfidreport.dto.RfidConsolidatedRow::getFacility, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(com.tamsen.rfidreport.dto.RfidConsolidatedRow::getName, String.CASE_INSENSITIVE_ORDER));

        int sNo = 1;
        for (com.tamsen.rfidreport.dto.RfidConsolidatedRow row : rows) row.setsNo(sNo++);

        logger.info("✅ RFID consolidated built: {} row(s), basis={}, {} to {}",
                rows.size(), useAll ? "ALL" : "ACTUAL", start, end);
        return rows;
    }

    private long formulaExpected(String dept, LocalDate day) {
        int interval = 30;
        if (dept != null && !dept.isBlank()) {
            try {
                Optional<DesignationIntervalRules> rule = rulesRepo
                        .findFirstByDesignationIgnoreCaseAndEffectiveDateLessThanEqualOrderByEffectiveDateDesc(dept.trim(), day);
                if (rule.isPresent() && rule.get().getIntervalMinutes() != null) {
                    interval = rule.get().getIntervalMinutes();
                }
            } catch (Exception ignored) { }
        }
        if (isSpecial(dept)) interval = Math.max(interval, 60);
        int hours = shiftHours > 0 ? shiftHours : 24;
        return (long) Math.ceil((hours * 60.0) / Math.max(1, interval));
    }

    private boolean isSpecial(String d) {
        if (d == null) return false;
        String x = d.trim().toLowerCase(Locale.ROOT);
        return x.contains("regional manager") || x.contains("executive") || x.contains("system administrator");
    }

    private long num(Object o) { return o instanceof Number ? ((Number) o).longValue() : 0L; }

    private String str(Object o) { return o == null ? "" : o.toString().trim(); }
}