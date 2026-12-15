package com.tamsen.rfidreport.controller;
import com.tamsen.rfidreport.dto.ApiResponse;
import com.tamsen.rfidreport.dto.AttemptDetailResponse;
import com.tamsen.rfidreport.service.AttemptDetailService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Attempt Detail Controller
 * Base path: /api/assessments/attempts
 *
 * புதிய API (New API):
 * GET /api/assessments/attempts/{attemptId}
 *
 * ஒரு student எந்த exam-ல் என்ன answer கொடுத்தார்,
 * correct answer என்ன, marks எவ்வளவு என்று
 * question by question காட்டும் API.
 */
@RestController
@RequestMapping("/api/assessments/attempts")
@RequiredArgsConstructor
@Slf4j
public class AttemptDetailController {

    private final AttemptDetailService attemptDetailService;

    /**
     * GET /api/assessments/attempts/{attemptId}
     *
     * Returns the full submission detail for one student's attempt:
     *   - Student info (name, email, employeeId, mobile)
     *   - Session + assessment info (name, date, location, pass percentage)
     *   - Score summary (marks, percentage, correct/wrong/skipped counts)
     *   - Per-question breakdown (question text, student's answer, correct answer, marks)
     *   - Certificate info if PASS (certificate number, download URL)
     *
     * Used by:
     *   - Inspector: to review what each student answered question by question
     *   - Student: to see their own detailed result
     *
     * Example: GET /api/assessments/attempts/5
     */
    @GetMapping("/{attemptId}")
    public ResponseEntity<ApiResponse<AttemptDetailResponse>> getAttemptDetail(
            @PathVariable Long attemptId) {
        log.info("[API] GET /api/assessments/attempts/{}", attemptId);
        AttemptDetailResponse detail = attemptDetailService.getAttemptDetail(attemptId);
        return ResponseEntity.ok(ApiResponse.success("Success.", detail));
    }
}
