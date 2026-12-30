package com.tamsen.rfidreport.controller;

import com.tamsen.rfidreport.dto.Response;
import com.tamsen.rfidreport.service.ReportLocationConfigService;
import com.tamsen.rfidreport.service.ReportLocationConfigService.*;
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
import java.util.Map;

@RestController
@RequestMapping("/api/report-location-config")
@PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN')")
public class ReportLocationConfigController {

    private final ReportLocationConfigService service;

    public ReportLocationConfigController(ReportLocationConfigService service) {
        this.service = service;
    }

    @GetMapping("/status")
    public Status status(@RequestParam long tenantId) {
        return service.status(tenantId);
    }

    @GetMapping("/companies")
    public Page<Choice> companies(@RequestParam long tenantId,
                                  @RequestParam(defaultValue = "") String q,
                                  @RequestParam(defaultValue = "0") int page,
                                  @RequestParam(defaultValue = "100") int size) {
        return service.companies(tenantId, q, page, size);
    }

    @GetMapping("/branches")
    public Page<Choice> branches(@RequestParam long tenantId, @RequestParam long companyId,
                                 @RequestParam(defaultValue = "") String q,
                                 @RequestParam(defaultValue = "0") int page,
                                 @RequestParam(defaultValue = "100") int size) {
        return service.branches(tenantId, companyId, q, page, size);
    }

    @GetMapping("/locations")
    public Page<LocationRow> list(@RequestParam long tenantId,
                                  @RequestParam(defaultValue = "") String q,
                                  @RequestParam(defaultValue = "0") int page,
                                  @RequestParam(defaultValue = "25") int size) {
        return service.list(tenantId, q, page, size);
    }

    @GetMapping("/sources")
    public Page<SourceRow> sources(@RequestParam long tenantId,
                                  @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                  @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                  @RequestParam(defaultValue = "") String q,
                                  @RequestParam(defaultValue = "0") int page,
                                  @RequestParam(defaultValue = "25") int size) {
        return service.sources(tenantId, from, to, q, page, size);
    }

    @GetMapping("/locations/{id}/towers")
    public Page<TowerRow> towers(@RequestParam long tenantId, @PathVariable long id,
                                 @RequestParam(defaultValue = "0") int page,
                                 @RequestParam(defaultValue = "25") int size) {
        return service.towers(tenantId, id, page, size);
    }

    @PostMapping("/locations")
    public ResponseEntity<Map<String, Long>> create(@RequestParam long tenantId,
                                                   @RequestBody CreateMapping input) {
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("id", service.create(tenantId, input)));
    }

    @PatchMapping("/locations/{id}/status")
    public ResponseEntity<Void> setActive(@RequestParam long tenantId, @PathVariable long id,
                                          @RequestBody SetActive active) {
        service.setActive(tenantId, id, active);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/locations/{id}/towers")
    public ResponseEntity<Void> addTower(@RequestParam long tenantId, @PathVariable long id,
                                         @RequestBody AddTower tower) {
        service.addTower(tenantId, id, tower);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/locations/{id}/towers/{towerId}")
    public ResponseEntity<Void> setTowerActive(@RequestParam long tenantId, @PathVariable long id,
                                               @PathVariable long towerId, @RequestBody SetActive active) {
        service.setTowerActive(tenantId, id, towerId, active);
        return ResponseEntity.noContent().build();
    }

    // Local to this new module. No changes to global advice / Assessment.
    @ExceptionHandler(BadSqlGrammarException.class)
    public ResponseEntity<Response> schemaMismatch(BadSqlGrammarException ex) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(new Response(503,
                "REPORT-CONFIG-503", "RFID configuration schema is unavailable or incompatible.",
                LocalDateTime.now()));
    }
}
