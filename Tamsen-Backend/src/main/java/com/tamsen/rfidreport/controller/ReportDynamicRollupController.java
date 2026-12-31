package com.tamsen.rfidreport.controller;

import com.tamsen.rfidreport.dto.Response;
import com.tamsen.rfidreport.service.ReportDynamicRollupService;
import com.tamsen.rfidreport.service.ReportDynamicRollupService.*;
import org.springframework.http.*;
import org.springframework.jdbc.BadSqlGrammarException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;

/** Admin-only controlled preparation; no automatic migration or write-on-read. */
@RestController
@RequestMapping("/api/report-dynamic-rollup")
@PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN')")
public class ReportDynamicRollupController {
    private final ReportDynamicRollupService service;
    public ReportDynamicRollupController(ReportDynamicRollupService service) { this.service = service; }

    @GetMapping("/status")
    public ResponseEntity<Status> status(@RequestParam long tenantId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.status(tenantId));
    }

    @PostMapping("/preview")
    public ResponseEntity<Result> preview(@RequestParam long tenantId, @RequestBody Request req) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.preview(tenantId, req));
    }

    @PostMapping("/prepare")
    public ResponseEntity<Result> prepare(@RequestParam long tenantId, @RequestBody Request req) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.write(tenantId, req));
    }

    @ExceptionHandler(BadSqlGrammarException.class)
    public ResponseEntity<Response> schemaMismatch(BadSqlGrammarException ex) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(new Response(503,
                "REPORT-DYNAMIC-503", "Dynamic report rollup schema is unavailable or incompatible.", LocalDateTime.now()));
    }
}
