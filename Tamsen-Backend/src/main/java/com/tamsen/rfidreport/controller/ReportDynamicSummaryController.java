package com.tamsen.rfidreport.controller;

import com.tamsen.rfidreport.dto.Response;
import com.tamsen.rfidreport.service.ReportDynamicSummaryService;
import com.tamsen.rfidreport.service.ReportDynamicSummaryService.*;
import com.tamsen.rfidreport.service.ReportTabularExportService;
import com.tamsen.rfidreport.service.ReportTabularExportService.Format;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.*;
import org.springframework.jdbc.BadSqlGrammarException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

/** New scoped read/export contract; old report routes remain untouched until parity verification. */
@RestController
@RequestMapping("/api/report-dynamic-summary")
@PreAuthorize("isAuthenticated()")
public class ReportDynamicSummaryController {
    private final ReportDynamicSummaryService service;
    private final ReportTabularExportService exports;

    public ReportDynamicSummaryController(ReportDynamicSummaryService service, ReportTabularExportService exports) {
        this.service = service;
        this.exports = exports;
    }

    @GetMapping
    public ResponseEntity<Result> list(@RequestParam long tenantId,
            @RequestParam(required = false) Long companyId, @RequestParam(required = false) Long branchId,
            @RequestParam(required = false) Long locationId, @RequestParam(required = false) Long towerId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) String employeeId, @RequestParam(required = false) String employeeSearch,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.list(
                new Filter(tenantId, companyId, branchId, locationId, towerId, fromDate, toDate, employeeId, employeeSearch),
                page, size));
    }

    @GetMapping("/export")
    public ResponseEntity<byte[]> export(@RequestParam long tenantId,
            @RequestParam(required = false) Long companyId, @RequestParam(required = false) Long branchId,
            @RequestParam(required = false) Long locationId, @RequestParam(required = false) Long towerId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) String employeeId, @RequestParam(required = false) String employeeSearch,
            @RequestParam(defaultValue = "pdf") String format) {
        Format chosen = Format.parse(format);
        Result result = service.exportRows(new Filter(tenantId, companyId, branchId, locationId, towerId,
                fromDate, toDate, employeeId, employeeSearch));
        // At one site tower IDs are meaningful columns. All-location exports
        // keep site-aware breakdowns rather than combining identical tower labels.
        Map<Long, String> columns = new TreeMap<>();
        if (locationId != null) for (Row row : result.rows())
            for (TowerCount tower : row.towers()) columns.putIfAbsent(tower.towerId(), tower.label());
        // Wide PDFs use a readable breakdown; CSV/XLSX keep dynamic columns.
        boolean breakdown = locationId == null || columns.isEmpty() || columns.size() > 100
                || (chosen == Format.PDF && columns.size() > 12);
        List<String> headers = new ArrayList<>(List.of("Location", "Employee ID", "Name", "Designation", "Days"));
        if (breakdown) headers.add("Tower counts");
        else headers.addAll(columns.values());
        headers.addAll(List.of("Actual", "Expected", "Missing", "Raw"));
        List<List<String>> rows = new ArrayList<>();
        for (Row row : result.rows()) {
            List<String> cells = new ArrayList<>(List.of(row.location(), row.employeeId(), row.employeeName(),
                    row.designation(), Integer.toString(row.employeeDays())));
            Map<Long, TowerCount> byId = new HashMap<>();
            for (TowerCount t : row.towers()) byId.put(t.towerId(), t);
            if (breakdown) {
                List<String> parts = new ArrayList<>();
                for (TowerCount t : row.towers()) parts.add(t.label() + ": " + display(t));
                cells.add(String.join("; ", parts));
            } else for (long id : columns.keySet()) cells.add(display(byId.get(id)));
            cells.addAll(List.of(Long.toString(row.total()), Long.toString(row.expected()),
                    Long.toString(row.missing()), Long.toString(row.rawCount())));
            rows.add(cells);
        }
        byte[] file = exports.render(chosen, "Dynamic RFID Daily Report",
                fromDate + " to " + toDate + " | " + rows.size() + " matching rows | " + result.timeZone(),
                headers, rows);
        String filename = "dynamic-rfid-report_" + fromDate + "_" + toDate + "." + chosen.extension();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .contentType(MediaType.parseMediaType(chosen.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(filename).build().toString())
                .body(file);
    }

    private static String display(TowerCount t) {
        return t == null ? "Unavailable" : t.count() == null
                ? "Unavailable (" + t.coveredDays() + " days configured)" : Long.toString(t.count());
    }

    @ExceptionHandler(BadSqlGrammarException.class)
    public ResponseEntity<Response> schemaMismatch(BadSqlGrammarException ex) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(new Response(503,
                "REPORT-DYNAMIC-503", "Dynamic report schema is unavailable or incompatible.", LocalDateTime.now()));
    }
}
