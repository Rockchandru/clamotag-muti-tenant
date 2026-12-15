package com.tamsen.rfidreport.controller;
import com.tamsen.rfidreport.dto.*;
import com.tamsen.rfidreport.model.Assessment;
import com.tamsen.rfidreport.model.AssessmentAttempt;
import com.tamsen.rfidreport.model.Question;
import com.tamsen.rfidreport.repository.AssessmentAttemptRepository;
import com.tamsen.rfidreport.service.AssessmentService;
import com.tamsen.rfidreport.service.EvaluationEngine;
import com.tamsen.rfidreport.service.VersioningService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.Map;

/**
 * Assessment Controller
 * Base path: /api/assessments
 *
 * FIX (Issue 3): GET /api/assessments/{id} and GET /api/assessments/session/{id}
 * now return AssessmentResponse DTO instead of raw Assessment entity.
 * This prevents ByteBuddyInterceptor crash caused by Assessment.session
 * being a lazy @OneToOne proxy that Jackson could not serialize.
 */
@RestController
@RequestMapping("/api/assessments")
@RequiredArgsConstructor
@Slf4j
public class AssessmentController {

    private final AssessmentService assessmentService;
    private final EvaluationEngine evaluationEngine;
    private final AssessmentAttemptRepository attemptRepository;
    private final VersioningService versioningService;

    /** POST /api/assessments — create assessment (optionally with questions) */
    @PostMapping
    public ResponseEntity<ApiResponse<AssessmentResponse>> createAssessment(
            @Valid @RequestBody CreateAssessmentRequest request) {
        log.info("[API] POST /api/assessments sessionId={}", request.getSessionId());
        Assessment assessment = assessmentService.createAssessment(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Assessment created.",
                        AssessmentResponse.from(assessment)));
    }

    /**
     * GET /api/assessments/{id}
     * FIX: returns AssessmentResponse DTO — no lazy proxy leak
     */
    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<AssessmentResponse>> getAssessment(
            @PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success("Success.",
                AssessmentResponse.from(assessmentService.findById(id))));
    }

    /**
     * GET /api/assessments/session/{sessionId}
     * FIX: returns AssessmentResponse DTO — fixes ByteBuddyInterceptor error
     */
    @GetMapping("/session/{sessionId}")
    public ResponseEntity<ApiResponse<AssessmentResponse>> getBySession(
            @PathVariable Long sessionId) {
        return ResponseEntity.ok(ApiResponse.success("Success.",
                AssessmentResponse.from(assessmentService.findBySessionId(sessionId))));
    }

    /** GET /api/assessments/{id}/questions */
    @GetMapping("/{id}/questions")
    public ResponseEntity<ApiResponse<List<Question>>> getQuestions(
            @PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success("Success.",
                assessmentService.getQuestions(id)));
    }

    /** POST /api/assessments/{id}/questions — add question */
    @PostMapping("/{id}/questions")
    public ResponseEntity<ApiResponse<Question>> addQuestion(
            @PathVariable Long id,
            @Valid @RequestBody QuestionRequest request) {
        log.info("[API] POST /api/assessments/{}/questions", id);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Question added.",
                        assessmentService.addQuestion(id, request)));
    }

    /** PUT /api/assessments/{id}/questions/{questionId} — edit question */
    @PutMapping("/{id}/questions/{questionId}")
    public ResponseEntity<ApiResponse<Question>> editQuestion(
            @PathVariable Long id,
            @PathVariable Long questionId,
            @Valid @RequestBody QuestionRequest request) {
        return ResponseEntity.ok(ApiResponse.success("Question updated.",
                assessmentService.editQuestion(id, questionId, request)));
    }

    /** DELETE /api/assessments/{id}/questions/{questionId} — delete question */
    @DeleteMapping("/{id}/questions/{questionId}")
    public ResponseEntity<ApiResponse<Void>> deleteQuestion(
            @PathVariable Long id,
            @PathVariable Long questionId) {
        assessmentService.deleteQuestion(id, questionId);
        return ResponseEntity.ok(ApiResponse.success("Question deleted."));
    }

    /** POST /api/assessments/{id}/activate */
    @PostMapping("/{id}/activate")
    public ResponseEntity<ApiResponse<AssessmentResponse>> activateAssessment(
            @PathVariable Long id,
            @RequestParam(defaultValue = "ADMIN") String activatedBy) {
        log.info("[API] POST /api/assessments/{}/activate by={}", id, activatedBy);
        Assessment assessment = assessmentService.activateAssessment(id, activatedBy);
        return ResponseEntity.ok(ApiResponse.success(
                "Assessment activated. Links sent to eligible students.",
                AssessmentResponse.from(assessment)));
    }

    /** POST /api/assessments/{id}/reassess */
    @PostMapping("/{id}/reassess")
    public ResponseEntity<ApiResponse<Map<String, Integer>>> createReassessment(
            @PathVariable Long id,
            @RequestParam(defaultValue = "ADMIN") String activatedBy) {
        log.info("[API] POST /api/assessments/{}/reassess by={}", id, activatedBy);
        int count = assessmentService.createReassessmentAttempts(id, activatedBy);
        return ResponseEntity.ok(ApiResponse.success(
                count + " re-assessment attempt(s) created and links sent.",
                Map.of("attemptsCreated", count)));
    }

    /** POST /api/assessments/submit — student submits answers */
    @PostMapping("/submit")
    public ResponseEntity<ApiResponse<AssessmentAttempt>> submitAssessment(
            @Valid @RequestBody SubmitAssessmentRequest request) {
        log.info("[API] POST /api/assessments/submit studentId={} assessmentId={}",
                request.getStudentId(), request.getAssessmentId());
        AssessmentAttempt attempt = evaluationEngine.submitAndEvaluate(request);
        String msg = Boolean.TRUE.equals(attempt.getPassFlag())
                ? "Assessment submitted. Congratulations, you PASSED!"
                : "Assessment submitted. Unfortunately you did not pass. Results emailed.";
        return ResponseEntity.ok(ApiResponse.success(msg, attempt));
    }

    /** GET /api/assessments/{id}/attempts — all attempts paginated */
    @GetMapping("/{id}/attempts")
    public ResponseEntity<ApiResponse<AssessmentPagedResponse<AssessmentAttempt>>> getAttempts(
            @PathVariable Long id,
            @RequestParam(defaultValue = "0")  int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "startedAt,desc") String sort) {
        String[] parts = sort.split(",");
        Sort.Direction dir = parts.length > 1 && parts[1].equalsIgnoreCase("asc")
                ? Sort.Direction.ASC : Sort.Direction.DESC;
        PageRequest pageable = PageRequest.of(page, size, Sort.by(dir, parts[0]));
        Page<AssessmentAttempt> pg = attemptRepository.findByAssessmentId(id, pageable);
        return ResponseEntity.ok(ApiResponse.success("Success.",
                AssessmentPagedResponse.of(pg)));
    }


    // ═══ NEW ENDPOINT (spec Part B.3) ═══

    /**
     * GET /api/assessments/{id}/versions
     * Lists all versions of an assessment (inspector audit/history view).
     */
    @GetMapping("/{id}/versions")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> getAssessmentVersions(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success("Success.", versioningService.getAssessmentVersions(id)));
    }
}
