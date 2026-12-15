package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.dto.RfidConsolidatedRow;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Staff (Nursing & Medical) report:
 *  - only the employees listed in rfid_staff_expected.csv
 *  - Expected punch = value given by management in that CSV (not the formula)
 *  - Total punch = same numbers as the RFID Management Consolidated Report
 *    (it re-uses RfidConsolidatedReportService.build, which is NOT modified)
 */
@Service
public class RfidStaffReportService {

    private static final Logger logger = LoggerFactory.getLogger(RfidStaffReportService.class);

    private final RfidConsolidatedReportService consolidatedService;
    private final ResourceLoader resourceLoader;

    /** classpath:rfid_staff_expected.csv  OR  file:/opt/app/rfid_staff_expected.csv (edit without rebuild) */
    @Value("${rfid.staff.file:classpath:rfid_staff_expected.csv}")
    private String staffFile;

    @Value("${rfid.staff.roomsPerLine:5}")
    private int roomsPerLine;

    @Value("${rfid.staff.title:RFID Report - Nursing & Medical Staff}")
    private String title;

    public RfidStaffReportService(RfidConsolidatedReportService consolidatedService,
                                  ResourceLoader resourceLoader) {
        this.consolidatedService = consolidatedService;
        this.resourceLoader = resourceLoader;
    }

    public String getTitle() { return title; }

    public static class Staff {
        public String empNo = "";
        public String name = "";
        public String designation = "";
        public String facility = "";
        public long expected;
    }

    // ---------------------------------------------------------------- load list
    public Map<String, Staff> loadStaff() {
        Map<String, Staff> map = new LinkedHashMap<>();
        try {
            Resource res = resourceLoader.getResource(staffFile.trim());
            if (!res.exists()) {
                logger.error("❌ RFID staff list file not found: {}", staffFile);
                return map;
            }
            try (BufferedReader br = new BufferedReader(
                    new InputStreamReader(res.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) {
                    String t = line.replace("\uFEFF", "").trim();
                    if (t.isEmpty() || t.startsWith("#")) continue;

                    List<String> c = parseCsvLine(t);
                    if (c.size() < 5) {
                        logger.warn("⚠️ RFID staff list: skipping bad line: {}", t);
                        continue;
                    }
                    if (c.get(0).trim().equalsIgnoreCase("emp_no")) continue;   // header

                    Staff s = new Staff();
                    s.empNo = c.get(0).trim();
                    s.name = c.get(1).trim();
                    s.designation = c.get(2).trim();
                    s.facility = c.get(3).trim();
                    try {
                        s.expected = Long.parseLong(c.get(4).trim());
                    } catch (NumberFormatException ex) {
                        logger.warn("⚠️ RFID staff list: bad expected value, skipping: {}", t);
                        continue;
                    }
                    if (s.empNo.isEmpty()) continue;
                    map.put(norm(s.empNo), s);
                }
            }
        } catch (Exception ex) {
            logger.error("❌ RFID staff list read failed ({}): {}", staffFile, ex.getMessage(), ex);
        }
        return map;
    }

    // ---------------------------------------------------------------- build
    public List<RfidConsolidatedRow> build(LocalDate start, LocalDate end, String clientCode) {

        if (end.isBefore(start)) { LocalDate t = start; start = end; end = t; }
        if (ChronoUnit.DAYS.between(start, end) > 31) end = start.plusDays(31);
        final long days = ChronoUnit.DAYS.between(start, end) + 1;

        Map<String, Staff> staff = loadStaff();
        if (staff.isEmpty()) {
            logger.warn("⚠️ RFID staff report: staff list is empty. Nothing to build.");
            return Collections.emptyList();
        }

        // same numbers as the consolidated report
        List<RfidConsolidatedRow> all = consolidatedService.build(start, end, clientCode);

        Map<String, List<RfidConsolidatedRow>> byEmp = new HashMap<>();
        if (all != null) {
            for (RfidConsolidatedRow r : all) {
                String k = norm(r.getEmployeeNo());
                if (staff.containsKey(k)) byEmp.computeIfAbsent(k, x -> new ArrayList<>()).add(r);
            }
        }

        final int perLine = Math.max(1, roomsPerLine);
        List<RfidConsolidatedRow> rows = new ArrayList<>();
        int found = 0;

        for (Map.Entry<String, Staff> en : staff.entrySet()) {
            Staff s = en.getValue();
            List<RfidConsolidatedRow> list = byEmp.get(en.getKey());

            RfidConsolidatedRow row = new RfidConsolidatedRow();
            row.setEmployeeNo(s.empNo);
            row.setDept(s.designation);                    // spelling-corrected designation
            row.setExpectedPunch(s.expected * days);       // management value

            if (list == null || list.isEmpty()) {
                // listed employee with no data in the period -> still shown with 0 punch
                row.setName(s.name);
                row.setFacility(s.facility);
                row.setRoomNo("-");
                row.setTotalPunch(0);
            } else {
                found++;
                long total = 0;
                String name = "";
                boolean multi = list.size() > 1;
                TreeSet<String> rooms = new TreeSet<>();

                // facility with the most punches first
                List<RfidConsolidatedRow> sorted = new ArrayList<>(list);
                sorted.sort((a, b) -> Long.compare(b.getTotalPunch(), a.getTotalPunch()));
                LinkedHashSet<String> facilities = new LinkedHashSet<>();

                for (RfidConsolidatedRow r : sorted) {
                    total += r.getTotalPunch();
                    if (name.isBlank() && r.getName() != null && !r.getName().isBlank()) name = r.getName().trim();
                    String fac = r.getFacility() == null ? "" : r.getFacility().trim();
                    if (!fac.isEmpty()) facilities.add(fac);

                    String rm = r.getRoomNo() == null ? "" : r.getRoomNo().replace("\n", " ");
                    for (String part : rm.split(",")) {
                        String p = part.trim();
                        if (p.isEmpty() || p.equals("-")) continue;
                        rooms.add(multi && !fac.isEmpty() ? fac + "-" + p : p);
                    }
                }

                row.setName(name.isBlank() ? s.name : name);
                row.setFacility(facilities.isEmpty() ? s.facility : String.join(", ", facilities));
                row.setRoomNo(RfidConsolidatedRow.formatRooms(rooms, perLine));
                row.setTotalPunch(total);
            }
            rows.add(row);
        }

        rows.sort(Comparator.comparingLong(RfidConsolidatedRow::getTotalPunch)
                .thenComparing(RfidConsolidatedRow::getFacility, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(RfidConsolidatedRow::getName, String.CASE_INSENSITIVE_ORDER));

        int sNo = 1;
        for (RfidConsolidatedRow r : rows) r.setsNo(sNo++);

        logger.info("✅ RFID staff report built: listed={} withData={} rows={} {} to {}",
                staff.size(), found, rows.size(), start, end);
        return rows;
    }

    // ---------------------------------------------------------------- helpers
    private String norm(String s) { return s == null ? "" : s.trim().toUpperCase(Locale.ROOT); }

    private List<String> parseCsvLine(String line) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean inQ = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (inQ) {
                if (ch == '"') {
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') { cur.append('"'); i++; }
                    else inQ = false;
                } else {
                    cur.append(ch);
                }
            } else {
                if (ch == '"') inQ = true;
                else if (ch == ',') { out.add(cur.toString()); cur.setLength(0); }
                else cur.append(ch);
            }
        }
        out.add(cur.toString());
        return out;
    }
}
