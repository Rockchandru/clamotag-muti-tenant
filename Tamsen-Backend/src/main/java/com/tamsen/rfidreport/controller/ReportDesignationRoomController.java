package com.tamsen.rfidreport.controller;

import com.tamsen.rfidreport.dto.Response;
import com.tamsen.rfidreport.service.ReportDesignationRoomService;
import com.tamsen.rfidreport.service.ReportDesignationRoomService.Filter;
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

@RestController
@RequestMapping("/api/report-designation-rooms")
@PreAuthorize("isAuthenticated()")
public class ReportDesignationRoomController {
    private final ReportDesignationRoomService service;
    private final ReportTabularExportService exports;

    public ReportDesignationRoomController(ReportDesignationRoomService service, ReportTabularExportService exports) {
        this.service = service;
        this.exports = exports;
    }

    @GetMapping
    public ResponseEntity<ReportDesignationRoomService.Result> list(
            @RequestParam long tenantId,
            @RequestParam(required = false) Long companyId,
            @RequestParam(required = false) Long branchId,
            @RequestParam(required = false) Long locationId,
            @RequestParam(required = false) Long towerId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) String employeeSearch,
            @RequestParam(required = false) String designationSearch,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.list(
                new Filter(tenantId, companyId, branchId, locationId, towerId, fromDate, toDate, employeeSearch, designationSearch),
                page, size));
    }

    @GetMapping("/export")
    public ResponseEntity<byte[]> export(
            @RequestParam long tenantId,
            @RequestParam(required = false) Long companyId,
            @RequestParam(required = false) Long branchId,
            @RequestParam(required = false) Long locationId,
            @RequestParam(required = false) Long towerId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) String employeeSearch,
            @RequestParam(required = false) String designationSearch,
            @RequestParam(defaultValue = "pdf") String format) {
        Format chosen = Format.parse(format);
        var result = service.exportRows(new Filter(tenantId, companyId, branchId, locationId, towerId,
                fromDate, toDate, employeeSearch, designationSearch));
        List<List<String>> rows = result.rows().stream().map(r -> List.of(
                r.getLocation(), r.getDesignation(), r.getEmployeeId(), r.getEmployeeName(), r.getRoomNumber(), displayTimeOrTower(r.getTower()),
                Long.toString(r.getPunchCount()), Long.toString(r.getExpectedPunch()), Long.toString(r.getMissingPunch()),
                displayTimeOrTower(r.getFirstPunch()), displayTimeOrTower(r.getLastPunch()), r.getVisitStatus())).toList();
        byte[] file = exports.render(chosen, "Designation Room Report",
                fromDate + " to " + toDate + " | " + rows.size() + " matching rows | " + result.timeZone(),
                List.of("Location", "Designation", "Employee ID", "Name", "Room", "Tower", "Actual",
                        "Expected", "Missing", "First entry (time)", "Last entry (time)", "Visit status"), rows);
        String name = "designation-room-report_" + fromDate + "_" + toDate + "." + chosen.extension();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .contentType(MediaType.parseMediaType(chosen.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(name).build().toString())
                .body(file);
    }

    private static String displayTimeOrTower(String value) {
        return value == null || value.isBlank() ? "Unknown" : value;
    }

    @ExceptionHandler(BadSqlGrammarException.class)
    public ResponseEntity<Response> schemaMismatch(BadSqlGrammarException ex) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(new Response(503,
                "REPORT-DESIGNATION-503", "Designation room reporting schema is unavailable or incompatible.", LocalDateTime.now()));
    }
}
