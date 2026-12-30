package com.tamsen.rfidreport.controller;

import com.tamsen.rfidreport.dto.Response;
import com.tamsen.rfidreport.service.ReportOfflineRoomService;
import com.tamsen.rfidreport.service.ReportTabularExportService;
import com.tamsen.rfidreport.service.ReportTabularExportService.Format;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.BadSqlGrammarException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** New report-only API; old Offline mail and legacy endpoints are unchanged. */
@RestController
@RequestMapping("/api/report-offline-rooms")
@PreAuthorize("isAuthenticated()")
public class ReportOfflineRoomController {
    private final ReportOfflineRoomService service;
    private final ReportTabularExportService exports;
    private static final DateTimeFormatter LAST_PUNCH = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    public ReportOfflineRoomController(ReportOfflineRoomService service, ReportTabularExportService exports) {
        this.service = service;
        this.exports = exports;
    }

    @GetMapping
    public ResponseEntity<ReportOfflineRoomService.Result> list(
            @RequestParam long tenantId,
            @RequestParam(required = false) Long companyId,
            @RequestParam(required = false) Long branchId,
            @RequestParam(required = false) Long locationId,
            @RequestParam(required = false) Long towerId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) String roomSearch,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(
                service.list(tenantId, companyId, branchId, locationId, towerId,
                        fromDate, toDate, roomSearch, page, size));
    }


    /** All matching authorized rows, not just the current screen page. */
    @GetMapping("/export")
    public ResponseEntity<byte[]> export(
            @RequestParam long tenantId,
            @RequestParam(required = false) Long companyId,
            @RequestParam(required = false) Long branchId,
            @RequestParam(required = false) Long locationId,
            @RequestParam(required = false) Long towerId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) String roomSearch,
            @RequestParam(defaultValue = "pdf") String format) {
        Format chosen = Format.parse(format);
        var result = service.exportRows(tenantId, companyId, branchId, locationId, towerId,
                fromDate, toDate, roomSearch);
        List<List<String>> rows = result.rows().stream().map(room -> List.of(
                room.location(),
                room.roomNumber() + " (Tower: " + (room.tower() == null || room.tower().isBlank()
                        ? "Unknown" : room.tower()) + ")",
                room.lastPunch() == null ? "Unknown" : LAST_PUNCH.format(room.lastPunch())
        )).toList();
        String period = result.fromDate() + " to " + result.toDate();
        byte[] file = exports.render(chosen, "Offline Room Report",
                period + " | " + rows.size() + " offline rooms | " + result.timeZone(),
                List.of("Location", "Room Number", "Last Punch (IST)"), rows);
        String filename = "offline-room-report_" + result.fromDate() + "_" + result.toDate() + "." + chosen.extension();
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .contentType(MediaType.parseMediaType(chosen.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(filename).build().toString())
                .body(file);
    }

    @ExceptionHandler({org.springframework.dao.QueryTimeoutException.class,
            org.springframework.transaction.TransactionTimedOutException.class})
    public ResponseEntity<Response> queryTimeout(RuntimeException ex) {
        return ResponseEntity.status(HttpStatus.GATEWAY_TIMEOUT).body(new Response(504,
                "REPORT-OFFLINE-504", "Offline room history query timed out. Select a specific location or tower.",
                LocalDateTime.now()));
    }

    @ExceptionHandler(BadSqlGrammarException.class)
    public ResponseEntity<Response> schemaMismatch(BadSqlGrammarException ex) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(new Response(503,
                "REPORT-OFFLINE-503", "Offline room reporting schema is unavailable or incompatible.",
                LocalDateTime.now()));
    }
}
