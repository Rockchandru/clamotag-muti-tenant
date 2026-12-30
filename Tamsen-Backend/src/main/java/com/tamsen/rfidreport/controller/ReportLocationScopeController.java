package com.tamsen.rfidreport.controller;

import com.tamsen.rfidreport.dto.Response;
import com.tamsen.rfidreport.service.ReportLocationScopeService;
import com.tamsen.rfidreport.service.ReportLocationScopeService.Choice;
import com.tamsen.rfidreport.service.ReportLocationScopeService.Page;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.BadSqlGrammarException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** Report-specific scoped options, deliberately separate from configuration privileges and legacy APIs. */
@RestController
@RequestMapping("/api/report-location-scope")
@PreAuthorize("isAuthenticated()")
public class ReportLocationScopeController {
    private final ReportLocationScopeService service;

    public ReportLocationScopeController(ReportLocationScopeService service) {
        this.service = service;
    }

    @GetMapping("/locations")
    public Page<Choice> locations(@RequestParam long tenantId,
                                  @RequestParam(required = false) Long companyId,
                                  @RequestParam(required = false) Long branchId,
                                  @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate businessDate,
                                  @RequestParam(defaultValue = "true") boolean activeOnly,
                                  @RequestParam(defaultValue = "0") int page,
                                  @RequestParam(defaultValue = "25") int size) {
        return service.locations(tenantId, companyId, branchId, businessDate, activeOnly, page, size);
    }

    @GetMapping("/locations/{locationId}/towers")
    public Page<Choice> towers(@RequestParam long tenantId,
                               @RequestParam(required = false) Long companyId,
                               @RequestParam(required = false) Long branchId,
                               @PathVariable long locationId,
                               @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate businessDate,
                               @RequestParam(defaultValue = "true") boolean activeOnly,
                               @RequestParam(defaultValue = "0") int page,
                               @RequestParam(defaultValue = "25") int size) {
        return service.towers(tenantId, companyId, branchId, locationId, businessDate, activeOnly, page, size);
    }

    @ExceptionHandler(BadSqlGrammarException.class)
    public ResponseEntity<Response> schemaMismatch(BadSqlGrammarException ex) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(new Response(503,
                "REPORT-SCOPE-503", "RFID ownership schema is unavailable or incompatible.",
                LocalDateTime.now()));
    }
}
