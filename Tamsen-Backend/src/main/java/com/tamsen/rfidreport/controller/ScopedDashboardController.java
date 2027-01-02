package com.tamsen.rfidreport.controller;

import com.tamsen.rfidreport.exception.CustomMessageException;
import com.tamsen.rfidreport.service.ScopedDashboardService;
import org.springframework.dao.DataAccessException;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.Map;

@RestController
@RequestMapping("/api/dashboard-summary")
public class ScopedDashboardController {
    private final ScopedDashboardService service;

    public ScopedDashboardController(ScopedDashboardService service) {
        this.service = service;
    }

    @GetMapping("/scoped")
    public ResponseEntity<?> read(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        try {
            return ResponseEntity.ok(service.read(from, to, page, size));
        } catch (CustomMessageException ex) {
            return ResponseEntity.status(ex.getStatus()).body(Map.of("message", ex.getMessage()));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("message", ex.getMessage()));
        } catch (DataAccessException ex) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Map.of("message", "Scoped dashboard data is temporarily unavailable."));
        }
    }
}
