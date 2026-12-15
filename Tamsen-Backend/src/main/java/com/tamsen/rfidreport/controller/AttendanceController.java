package com.tamsen.rfidreport.controller;
import com.tamsen.rfidreport.dto.AttendanceResponse;
import com.tamsen.rfidreport.dto.MarkAttendanceRequest;
import com.tamsen.rfidreport.dto.ApiResponse;
import com.tamsen.rfidreport.enums.AttendanceStatus;
import com.tamsen.rfidreport.model.Attendance;
import com.tamsen.rfidreport.service.AttendanceService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.Map;

/**
 * Attendance Management API
 * Base path: /api/attendance
 *
 * FIX (roster bug): GET /api/attendance/session/{sessionId} now returns
 * the FULL registered roster (every registered student), with
 * attendanceStatus = null for students not yet marked, instead of only
 * returning students that already had a row in the attendance table.
 */
@RestController
@RequestMapping("/api/attendance")
@RequiredArgsConstructor
@Slf4j
public class AttendanceController {

    private final AttendanceService attendanceService;

    /** POST /api/attendance — mark single student */
    @PostMapping
    public ResponseEntity<ApiResponse<AttendanceResponse>> markAttendance(
            @Valid @RequestBody MarkAttendanceRequest request) {
        log.info("[API] POST /api/attendance studentId={} sessionId={} status={}",
                request.getStudentId(), request.getSessionId(),
                request.getAttendanceStatus());
        Attendance attendance = attendanceService.markAttendance(request);
        return ResponseEntity.ok(ApiResponse.success(
                "Attendance marked successfully.",
                AttendanceResponse.from(attendance)));
    }

    /** POST /api/attendance/bulk — mark multiple students */
    @PostMapping("/bulk")
    public ResponseEntity<ApiResponse<Void>> bulkMarkAttendance(
            @RequestBody List<@Valid MarkAttendanceRequest> requests) {
        log.info("[API] POST /api/attendance/bulk count={}", requests.size());
        attendanceService.bulkMarkAttendance(requests);
        return ResponseEntity.ok(ApiResponse.success(
                "Bulk attendance marked for " + requests.size() + " student(s)."));
    }

    /**
     * GET /api/attendance/session/{sessionId}
     * Returns the FULL ROSTER: every registered student for the session,
     * each with their attendance status (or null if not yet marked).
     */
    @GetMapping("/session/{sessionId}")
    public ResponseEntity<ApiResponse<List<AttendanceResponse>>> getBySession(
            @PathVariable Long sessionId) {
        // Service returns DTOs directly — roster merge happens in the service layer.
        List<AttendanceResponse> list = attendanceService.getAttendanceBySession(sessionId);
        return ResponseEntity.ok(ApiResponse.success("Success.", list));
    }

    /** GET /api/attendance/session/{sessionId}/student/{studentId} */
    @GetMapping("/session/{sessionId}/student/{studentId}")
    public ResponseEntity<ApiResponse<AttendanceResponse>> getAttendance(
            @PathVariable Long sessionId,
            @PathVariable Long studentId) {
        Attendance att = attendanceService.getAttendance(studentId, sessionId);
        return ResponseEntity.ok(ApiResponse.success("Success.",
                AttendanceResponse.from(att)));
    }

    /** GET /api/attendance/session/{sessionId}/summary */
    @GetMapping("/session/{sessionId}/summary")
    public ResponseEntity<ApiResponse<Map<String, Long>>> getSessionSummary(
            @PathVariable Long sessionId) {
        Map<String, Long> summary = Map.of(
                "present",  attendanceService.countBySessionAndStatus(
                        sessionId, AttendanceStatus.PRESENT),
                "absent",   attendanceService.countBySessionAndStatus(
                        sessionId, AttendanceStatus.ABSENT),
                "late",     attendanceService.countBySessionAndStatus(
                        sessionId, AttendanceStatus.LATE),
                "unmarked", attendanceService.countUnmarkedAttendance(sessionId)
        );
        return ResponseEntity.ok(ApiResponse.success("Success.", summary));
    }

    /** GET /api/attendance/session/{sessionId}/student/{studentId}/eligible */
    @GetMapping("/session/{sessionId}/student/{studentId}/eligible")
    public ResponseEntity<ApiResponse<Map<String, Boolean>>> checkEligibility(
            @PathVariable Long sessionId,
            @PathVariable Long studentId) {
        boolean eligible =
                attendanceService.isEligibleForAssessment(studentId, sessionId);
        return ResponseEntity.ok(ApiResponse.success("Success.",
                Map.of("eligible", eligible)));
    }
}