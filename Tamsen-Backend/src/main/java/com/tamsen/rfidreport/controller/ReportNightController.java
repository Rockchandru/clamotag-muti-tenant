package com.tamsen.rfidreport.controller;

import com.tamsen.rfidreport.dto.Response;
import com.tamsen.rfidreport.service.ReportNightService;
import com.tamsen.rfidreport.service.ReportNightService.Filter;
import com.tamsen.rfidreport.service.ReportTabularExportService;
import com.tamsen.rfidreport.service.ReportTabularExportService.Format;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.*;
import org.springframework.jdbc.BadSqlGrammarException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Scoped UI only; no sender, send-now or scheduled job dependency. */
@RestController
@RequestMapping("/api/report-night")
@PreAuthorize("isAuthenticated()")
public class ReportNightController {
    private final ReportNightService service;
    private final ReportTabularExportService exports;

    public ReportNightController(ReportNightService service, ReportTabularExportService exports) {
        this.service = service;
        this.exports = exports;
    }

    @GetMapping
    public ResponseEntity<ReportNightService.Result> list(
            @RequestParam long tenantId,
            @RequestParam(required = false) Long companyId,
            @RequestParam(required = false) Long branchId,
            @RequestParam(required = false) Long locationId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate nightDate,
            @RequestParam(required = false) String employeeSearch,
            @RequestParam(required = false) String designationSearch,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.list(
                new Filter(tenantId, companyId, branchId, locationId, nightDate, employeeSearch, designationSearch),
                page, size));
    }

    @GetMapping("/export")
    public ResponseEntity<byte[]> export(
            @RequestParam long tenantId,
            @RequestParam(required = false) Long companyId,
            @RequestParam(required = false) Long branchId,
            @RequestParam(required = false) Long locationId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate nightDate,
            @RequestParam(required = false) String employeeSearch,
            @RequestParam(required = false) String designationSearch,
            @RequestParam(defaultValue = "pdf") String format) {
        Format chosen = Format.parse(format);
        var result = service.exportRows(new Filter(tenantId, companyId, branchId, locationId,
                nightDate, employeeSearch, designationSearch));
        List<List<String>> rows = result.rows().stream().map(row -> List.of(
                row.location(), row.employeeId(), row.employeeName(), row.designation(), row.roomNumber(),
                Long.toString(row.expectedPunch()), Long.toString(row.totalPunch()))).toList();
        byte[] bytes = exports.render(chosen, "Night Report",
                result.windowStart() + " to " + result.windowEnd() + " | " + result.timeZone()
                        + " | " + result.punchBasis() + " | " + rows.size() + " matching rows",
                List.of("Location", "Employee ID", "Employee Name", "Designation", "Room Numbers",
                        "Expected Punch", "Total Punch"), rows);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .contentType(MediaType.parseMediaType(chosen.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename("night-report_" + nightDate + "." + chosen.extension()).build().toString())
                .body(bytes);
    }

    @ExceptionHandler({org.springframework.dao.QueryTimeoutException.class,
            org.springframework.transaction.TransactionTimedOutException.class})
    public ResponseEntity<Response> timeout(RuntimeException ex) {
        return ResponseEntity.status(HttpStatus.GATEWAY_TIMEOUT).body(new Response(504,
                "REPORT-NIGHT-504", "Night report query timed out. Select a specific location or employee.",
                LocalDateTime.now()));
    }

    @ExceptionHandler(BadSqlGrammarException.class)
    public ResponseEntity<Response> schemaMismatch(BadSqlGrammarException ex) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(new Response(503,
                "REPORT-NIGHT-503", "Night reporting schema is unavailable or incompatible.", LocalDateTime.now()));
    }
}
