package com.tamsen.rfidreport.controller;
import com.tamsen.rfidreport.dto.ApiResponse;
import com.tamsen.rfidreport.dto.AssessmentPagedResponse;
import com.tamsen.rfidreport.dto.CreateSessionRequest;
import com.tamsen.rfidreport.enums.SessionStatus;
import com.tamsen.rfidreport.model.Session;
import com.tamsen.rfidreport.service.RecurringDeliveryScheduleService;
import com.tamsen.rfidreport.service.SessionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.Map;

/**
 * Session Management API
 *
 * Base path: /api/sessions
 */

@RestController
@RequestMapping("/api/sessions")
@RequiredArgsConstructor
@Slf4j
public class SessionController {

    private final SessionService sessionService;
    private final RecurringDeliveryScheduleService recurringScheduleService;

    @PostMapping
    public ResponseEntity<ApiResponse<Session>> createSession(@Valid @RequestBody CreateSessionRequest request) {
        log.info("[API] POST /api/sessions name={}", request.getSessionName());
        Session session = sessionService.createSession(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Session created successfully.", session));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<Session>> updateSession(@PathVariable Long id, @Valid @RequestBody CreateSessionRequest request) {
        log.info("[API] PUT /api/sessions/{}", id);
        Session session = sessionService.updateSession(id, request);
        return ResponseEntity.ok(ApiResponse.success("Session updated successfully.", session));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<Session>> getSession(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success("Success.", sessionService.findById(id)));
    }

    @GetMapping("/code/{code}")
    public ResponseEntity<ApiResponse<Session>> getByCode(@PathVariable String code) {
        return ResponseEntity.ok(ApiResponse.success("Success.", sessionService.findByCode(code)));
    }

    @GetMapping
    public ResponseEntity<ApiResponse<AssessmentPagedResponse<Session>>> searchSessions(
            @RequestParam(required = false) SessionStatus status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt,desc") String sort) {

        String[] sortParts = sort.split(",");
        Sort.Direction direction = sortParts.length > 1 && sortParts[1].equalsIgnoreCase("asc")
                ? Sort.Direction.ASC : Sort.Direction.DESC;
        PageRequest pageable = PageRequest.of(page, size, Sort.by(direction, sortParts[0]));
        AssessmentPagedResponse<Session> result = sessionService.searchSessions(status, fromDate, toDate, keyword, pageable);
        return ResponseEntity.ok(ApiResponse.success("Success.", result));
    }

    @PatchMapping("/{id}/publish")
    public ResponseEntity<ApiResponse<Session>> publishSession(@PathVariable Long id, @RequestParam(defaultValue = "ADMIN") String performedBy) {
        Session session = sessionService.publishSession(id, performedBy);
        return ResponseEntity.ok(ApiResponse.success("Session published.", session));
    }

    @PatchMapping("/{id}/status")
    public ResponseEntity<ApiResponse<Session>> updateStatus(@PathVariable Long id, @RequestParam SessionStatus status, @RequestParam(defaultValue = "ADMIN") String performedBy) {
        Session session = sessionService.updateStatus(id, status, performedBy);
        return ResponseEntity.ok(ApiResponse.success("Session status updated.", session));
    }

    @DeleteMapping("/{id}/cancel")
    public ResponseEntity<ApiResponse<Void>> cancelSession(@PathVariable Long id, @RequestParam(defaultValue = "ADMIN") String performedBy) {
        sessionService.cancelSession(id, performedBy);
        return ResponseEntity.ok(ApiResponse.success("Session cancelled."));
    }

    // ═══ NEW ENDPOINTS (spec Part A.5) ═══

    /**
     * GET /api/sessions/{id}/recurring-status
     * Lists all registered students' recurring schedule status with
     * LIVE-COMPUTED nextDeliveryDate.
     */
    @GetMapping("/{id}/recurring-status")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getRecurringStatus(@PathVariable Long id) {
        Map<String, Object> status = recurringScheduleService.getRecurringStatus(id);
        return ResponseEntity.ok(ApiResponse.success("Success.", status));
    }

    /**
     * PATCH /api/sessions/{id}/recurring/stop
     * Manually stops ALL ACTIVE schedules for the session immediately.
     */
    @PatchMapping("/{id}/recurring/stop")
    public ResponseEntity<ApiResponse<Void>> stopRecurring(@PathVariable Long id) {
        sessionService.findById(id); // verify exists
        recurringScheduleService.stopAllActiveForSession(id);
        return ResponseEntity.ok(ApiResponse.success("Recurring delivery stopped for all active students in this session.", null));
    }
}