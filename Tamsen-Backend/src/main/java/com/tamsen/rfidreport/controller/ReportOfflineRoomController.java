package com.tamsen.rfidreport.controller;

import com.tamsen.rfidreport.dto.Response;
import com.tamsen.rfidreport.service.ReportOfflineRoomService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.BadSqlGrammarException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** New report-only API; old Offline mail and legacy endpoints are unchanged. */
@RestController
@RequestMapping("/api/report-offline-rooms")
@PreAuthorize("isAuthenticated()")
public class ReportOfflineRoomController {
    private final ReportOfflineRoomService service;

    public ReportOfflineRoomController(ReportOfflineRoomService service) {
        this.service = service;
    }

    @GetMapping
    public ReportOfflineRoomService.Result list(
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
        return service.list(tenantId, companyId, branchId, locationId, towerId,
                fromDate, toDate, roomSearch, page, size);
    }

    @ExceptionHandler(BadSqlGrammarException.class)
    public ResponseEntity<Response> schemaMismatch(BadSqlGrammarException ex) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(new Response(503,
                "REPORT-OFFLINE-503", "Offline room reporting schema is unavailable or incompatible.",
                LocalDateTime.now()));
    }
}
