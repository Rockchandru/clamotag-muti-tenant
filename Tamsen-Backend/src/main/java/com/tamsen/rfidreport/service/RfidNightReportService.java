package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.model.DesignationIntervalRules;
import com.tamsen.rfidreport.repository.DesignationIntervalRulesRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
public class RfidNightReportService {

    private static final Logger logger = LoggerFactory.getLogger(RfidNightReportService.class);

    private final JdbcTemplate jdbcTemplate;
    private final DesignationIntervalRulesRepository rulesRepo;

    @Value("${rfid.night.startTime:22:00}")
    private String startTimeStr;

    @Value("${rfid.night.endTime:06:00}")
    private String endTimeStr;

    @Value("${rfid.night.punchBasis:ACTUAL}")
    private String punchBasis;

    @Value("${rfid.night.debounceSeconds:30}")
    private long debounceSeconds;

    @Value("${rfid.night.minPunches:3}")
    private long minPunches;

    @Value("${rfid.night.excludeDesignations:}")
    private String excludeDesignationsCsv;

    /** ஒரு வரிக்கு எத்தனை room. */
    @Value("${rfid.night.roomsPerLine:5}")
    private int roomsPerLine;

    public RfidNightReportService(JdbcTemplate jdbcTemplate, DesignationIntervalRulesRepository rulesRepo) {
        this.jdbcTemplate = jdbcTemplate;
        this.rulesRepo = rulesRepo;
    }

    public LocalDateTime[] window(LocalDate date) {
        LocalTime s = LocalTime.parse(startTimeStr.trim());
        LocalTime e = LocalTime.parse(endTimeStr.trim());
        LocalDateTime ws = date.atTime(s);
        LocalDateTime we = e.isAfter(s) ? date.atTime(e) : date.plusDays(1).atTime(e);
        return new LocalDateTime[]{ws, we};
    }

    public String windowText() {
        return fmt(LocalTime.parse(startTimeStr.trim())) + " to " + fmt(LocalTime.parse(endTimeStr.trim()));
    }

    private String fmt(LocalTime t) {
        return t.format(DateTimeFormatter.ofPattern(t.getMinute() == 0 ? "h a" : "h:mm a", Locale.ENGLISH));
    }

    private static class Emp {
        String clientCode = "";
        String empNo = "";
        String name = "";
        String dept = "";
        String loc = "";
        Map<String, TreeSet<LocalDateTime>> rooms = new HashMap<>();
    }

    public List<com.tamsen.rfidreport.dto.RfidConsolidatedRow> build(LocalDate date, String clientCode) {

        LocalDateTime[] w = window(date);
        LocalDateTime ws = w[0], we = w[1];
        long windowMinutes = Math.max(1, Duration.between(ws, we).toMinutes());

        String sql =
                "SELECT e.client_code AS clientCode, e.employee_no AS employeeNo, " +
                        "       TRIM(e.name) AS name, TRIM(e.designation) AS dept, " +
                        "       UPPER(TRIM(e.location)) AS loc, " +
                        "       COALESCE(NULLIF(TRIM(e.room_number), ''), NULLIF(TRIM(e.location), '')) AS room, " +
                        "       e.date AS d, e.time_from_device AS t " +
                        "FROM Main e " +
                        "WHERE e.date BETWEEN ? AND ? " +
                        "  AND TIMESTAMP(e.date, e.time_from_device) >= ? " +
                        "  AND TIMESTAMP(e.date, e.time_from_device) <  ? " +
                        "  AND e.employee_no IS NOT NULL AND TRIM(e.employee_no) <> '' " +
                        "  AND (? IS NULL OR ? = '' OR e.client_code = ?)";

        DateTimeFormatter dtf = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
        List<Map<String, Object>> raw;
        try {
            raw = jdbcTemplate.queryForList(sql,
                    ws.toLocalDate().toString(), we.toLocalDate().toString(),
                    ws.format(dtf), we.format(dtf),
                    clientCode, clientCode, clientCode);
        } catch (Exception ex) {
            logger.error("❌ RFID night report query failed: {}", ex.getMessage(), ex);
            return Collections.emptyList();
        }

        Map<String, Emp> emps = new LinkedHashMap<>();
        for (Map<String, Object> r : raw) {
            LocalDateTime ts = toDateTime(r.get("d"), r.get("t"));
            if (ts == null || ts.isBefore(ws) || !ts.isBefore(we)) continue;

            String cc = str(r.get("clientCode"));
            String emp = str(r.get("employeeNo"));
            String loc = str(r.get("loc"));
            String key = cc + "|" + emp + "|" + loc;

            Emp e = emps.computeIfAbsent(key, k -> new Emp());
            e.clientCode = cc;
            e.empNo = emp;
            e.loc = loc;
            if (e.name.isBlank()) e.name = str(r.get("name"));
            if (e.dept.isBlank()) e.dept = str(r.get("dept"));

            String room = str(r.get("room"));
            if (room.isBlank()) room = "UNKNOWN";
            e.rooms.computeIfAbsent(room, k -> new TreeSet<>()).add(ts);
        }

        Set<String> excluded = new HashSet<>();
        if (excludeDesignationsCsv != null && !excludeDesignationsCsv.isBlank()) {
            for (String s : excludeDesignationsCsv.split(",")) {
                if (!s.isBlank()) excluded.add(s.trim().toUpperCase(Locale.ROOT));
            }
        }

        final boolean useAll = "ALL".equalsIgnoreCase(punchBasis);
        final int perLine = Math.max(1, roomsPerLine);
        List<com.tamsen.rfidreport.dto.RfidConsolidatedRow> rows = new ArrayList<>();

        for (Emp e : emps.values()) {
            if (excluded.contains(e.dept.toUpperCase(Locale.ROOT))) continue;

            int interval = ruleInterval(e.dept, date);
            long actual = 0, collapsedTotal = 0;

            for (TreeSet<LocalDateTime> set : e.rooms.values()) {
                List<LocalDateTime> times = new ArrayList<>(set);

                for (int i = 0; i + 1 < times.size(); i += 2) {
                    long secs = Duration.between(times.get(i), times.get(i + 1)).getSeconds();
                    if (secs > 0 && secs <= 12 * 3600) actual++;
                }

                LocalDateTime last = null;
                List<LocalDateTime> debounced = new ArrayList<>();
                for (LocalDateTime t : times) {
                    if (last == null || Duration.between(last, t).getSeconds() >= debounceSeconds) {
                        debounced.add(t);
                        last = t;
                    }
                }
                LocalDateTime windowStart = null;
                for (LocalDateTime t : debounced) {
                    if (windowStart == null || Duration.between(windowStart, t).getSeconds() / 60 >= interval) {
                        collapsedTotal++;
                        windowStart = t;
                    }
                }
            }

            int effective = isSpecial(e.dept) ? Math.max(interval, 60) : interval;
            long expected = (long) Math.ceil(windowMinutes / (double) Math.max(1, effective));
            long total = useAll ? collapsedTotal : actual;

            if (total < minPunches) continue;   // day staff filter

            com.tamsen.rfidreport.dto.RfidConsolidatedRow row = new com.tamsen.rfidreport.dto.RfidConsolidatedRow();
            row.setEmployeeNo(e.empNo);
            row.setName(e.name);
            row.setFacility(e.loc);
            row.setDept(e.dept);
            row.setRoomNo(com.tamsen.rfidreport.dto.RfidConsolidatedRow.formatRooms(e.rooms.keySet(), perLine));
            row.setExpectedPunch(expected);
            row.setTotalPunch(total);
            rows.add(row);
        }

        rows.sort(Comparator.comparingLong(com.tamsen.rfidreport.dto.RfidConsolidatedRow::getTotalPunch)
                .thenComparing(com.tamsen.rfidreport.dto.RfidConsolidatedRow::getFacility, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(com.tamsen.rfidreport.dto.RfidConsolidatedRow::getName, String.CASE_INSENSITIVE_ORDER));

        int sNo = 1;
        for (com.tamsen.rfidreport.dto.RfidConsolidatedRow row : rows) row.setsNo(sNo++);

        logger.info("✅ RFID night report built: {} employee(s) for window {} -> {}", rows.size(), ws, we);
        return rows;
    }

    private int ruleInterval(String dept, LocalDate day) {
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
        return Math.max(1, interval);
    }

    private boolean isSpecial(String d) {
        if (d == null) return false;
        String x = d.trim().toLowerCase(Locale.ROOT);
        return x.contains("regional manager") || x.contains("executive") || x.contains("system administrator");
    }

    private LocalDateTime toDateTime(Object d, Object t) {
        try {
            LocalDate ld;
            if (d instanceof java.sql.Date) ld = ((java.sql.Date) d).toLocalDate();
            else if (d instanceof java.sql.Timestamp) ld = ((java.sql.Timestamp) d).toLocalDateTime().toLocalDate();
            else ld = LocalDate.parse(d.toString().substring(0, 10));

            LocalTime lt;
            if (t instanceof java.sql.Time) lt = ((java.sql.Time) t).toLocalTime();
            else if (t instanceof java.sql.Timestamp) lt = ((java.sql.Timestamp) t).toLocalDateTime().toLocalTime();
            else lt = LocalTime.parse(t.toString());
            return LocalDateTime.of(ld, lt);
        } catch (Exception ex) {
            return null;
        }
    }

    private String str(Object o) { return o == null ? "" : o.toString().trim(); }
}