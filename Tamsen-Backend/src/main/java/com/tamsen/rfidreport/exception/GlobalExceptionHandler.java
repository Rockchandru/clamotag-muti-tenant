package com.tamsen.rfidreport.exception;


import com.tamsen.rfidreport.dto.ApiResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;

import com.tamsen.rfidreport.dto.Response;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

@ControllerAdvice
public class GlobalExceptionHandler{

    @ExceptionHandler(UserDetailsNotFoundException.class)
    public ResponseEntity<Response> handleUserDetailsNotFoundException(UserDetailsNotFoundException ex) {
        Response errorResponse = new Response(
                ex.getStatus().value(),
                ex.getErrorCode(),
                ex.getMessage(),
                LocalDateTime.now()
        );
        return new ResponseEntity<>(errorResponse, ex.getStatus());
    }
    @ExceptionHandler(CustomMessageException.class)
    public ResponseEntity<Response> handleCustomMessageException(CustomMessageException ex) {
        Response errorResponse = new Response(
                ex.getStatus().value(),
                ex.getErrorCode(),
                ex.getMessage(),
                LocalDateTime.now()
        );
        return new ResponseEntity<>(errorResponse, ex.getStatus());
    }

    @ExceptionHandler(JwtAuthenticationException.class)
    public ResponseEntity<Response> handleJWTAuthenticationException(JwtAuthenticationException ex) {
        Response errorResponse = new Response(
                ex.getStatus().value(),
                ex.getErrorCode(),
                ex.getMessage(),
                LocalDateTime.now()
        );
        return new ResponseEntity<>(errorResponse, ex.getStatus());
    }

    @ExceptionHandler(UserNameAlreadyExistsException.class)
    public ResponseEntity<Response> handleUserNameAlreadyExists(UserNameAlreadyExistsException ex) {
        Response errorResponse = new Response(
                ex.getStatus().value(),
                ex.getErrorCode(),
                ex.getMessage(),
                LocalDateTime.now()
        );
        return new ResponseEntity<>(errorResponse, ex.getStatus());
    }

    @ExceptionHandler(MandatoryFieldException.class)
    public ResponseEntity<Response> handleMandatoryField(MandatoryFieldException ex) {
        Response errorResponse = new Response(
                ex.getStatus().value(),
                ex.getErrorCode(),
                ex.getMessage(),
                LocalDateTime.now()
        );
        return new ResponseEntity<>(errorResponse, ex.getStatus());
    }

    @ExceptionHandler(RoleNameAlreadyExistsException.class)
    public ResponseEntity<Response> handleRoleNameAlreadyExists(RoleNameAlreadyExistsException ex) {
        Response errorResponse = new Response(
                ex.getStatus().value(),
                ex.getErrorCode(),
                ex.getMessage(),
                LocalDateTime.now()
        );
        return new ResponseEntity<>(errorResponse, ex.getStatus());
    }

    @ExceptionHandler(RoleNotFoundException.class)
    public ResponseEntity<Response> handleRoleNotFound(RoleNotFoundException ex) {
        Response errorResponse = new Response(
                ex.getStatus().value(),
                ex.getErrorCode(),
                ex.getMessage(),
                LocalDateTime.now()
        );
        return new ResponseEntity<>(errorResponse, ex.getStatus());
    }
    @ExceptionHandler(PermissionNotFoundException.class)
    public ResponseEntity<Response> handlePermissionsNotFound(RoleNotFoundException ex) {
        Response errorResponse = new Response(
                ex.getStatus().value(),
                ex.getErrorCode(),
                ex.getMessage(),
                LocalDateTime.now()
        );
        return new ResponseEntity<>(errorResponse, ex.getStatus());
    }
    @ExceptionHandler(RoleAssignmentException.class)
    public ResponseEntity<Response> handleRoleNotAssigned(RoleNotFoundException ex) {
        Response errorResponse = new Response(
                ex.getStatus().value(),
                ex.getErrorCode(),
                ex.getMessage(),
                LocalDateTime.now()
        );
        return new ResponseEntity<>(errorResponse, ex.getStatus());
    }

    // ── 404 Not Found  newly added globle methods for assesment exceptions ─────────────────────────────────────────────────────────


    @ExceptionHandler({StudentNotFoundException.class,
            SessionNotFoundException.class,
            AssessmentNotFoundException.class,
            RegistrationNotFoundException.class,
            AttendanceNotFoundException.class})
    public ResponseEntity<ApiResponse<Void>> handleNotFound(RuntimeException ex) {

        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(ApiResponse.error(ex.getMessage()));
    }

    // ── 400 Bad Request ───────────────────────────────────────────────────────

    @ExceptionHandler({DuplicateRegistrationException.class,
            SessionCapacityExceededException.class,
            RegistrationPeriodException.class})
    public ResponseEntity<ApiResponse<Void>> handleBadRequest(RuntimeException ex) {

        return ResponseEntity.badRequest()
                .body(ApiResponse.error(ex.getMessage()));
    }

    // ── 400 Bad Request — wrong Content-Type or malformed JSON body ─────────────
    // FIX: previously these had no handler and fell through to Spring's default
    // error page instead of the standard { "success": false, "message": "..." }
    // envelope. Root cause is always client-side (e.g. Postman/frontend sending
    // Content-Type: text/plain instead of application/json on POST endpoints
    // that expect @RequestBody, such as /api/assessments/submit).

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ApiResponse<Void>> handleUnsupportedMediaType(
            HttpMediaTypeNotSupportedException ex) {

        return ResponseEntity.status(HttpStatus.UNSUPPORTED_MEDIA_TYPE)
                .body(ApiResponse.error(
                        "Request Content-Type must be 'application/json'. " +
                                "Received: " + ex.getContentType() +
                                ". Set the Content-Type header to application/json and send a JSON body."));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiResponse<Void>> handleUnreadableBody(
            HttpMessageNotReadableException ex) {

        return ResponseEntity.badRequest()
                .body(ApiResponse.error(
                        "Request body is missing or not valid JSON. " +
                                "Check that Content-Type is application/json and the body is well-formed JSON."));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Map<String, String>>> handleValidation(
            MethodArgumentNotValidException ex) {
        Map<String, String> errors = new HashMap<>();
        ex.getBindingResult().getAllErrors().forEach(error -> {
            String field = ((FieldError) error).getField();
            errors.put(field, error.getDefaultMessage());
        });

        return ResponseEntity.badRequest()
                .body(ApiResponse.<Map<String, String>>builder()
                        .success(false)
                        .message("Validation failed")
                        .data(errors)
                        .build());
    }

    // ── 403 Forbidden ─────────────────────────────────────────────────────────

    @ExceptionHandler(AssessmentAccessDeniedException.class)
    public ResponseEntity<ApiResponse<Void>> handleAccessDenied(AssessmentAccessDeniedException ex) {

        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(ApiResponse.error(ex.getMessage()));
    }

    // ── RBAC-004 / RBAC-008: Spring Security @PreAuthorize denials must be 403,
    //    never fall through to the generic 500 handler. ─────────────────────────
    @ExceptionHandler(org.springframework.security.access.AccessDeniedException.class)
    public ResponseEntity<ApiResponse<Void>> handleSpringAccessDenied(
            org.springframework.security.access.AccessDeniedException ex) {

        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(ApiResponse.error("Access denied — you do not have permission to perform this action."));
    }

    // ── 500 Internal Server Error ─────────────────────────────────────────────

    @ExceptionHandler(CertificateGenerationException.class)
    public ResponseEntity<ApiResponse<Void>> handleCertGen(CertificateGenerationException ex) {

        return ResponseEntity.internalServerError()
                .body(ApiResponse.error("Certificate generation failed: " + ex.getMessage()));
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiResponse<Void>> handleFileSizeExceeded(MaxUploadSizeExceededException ex) {

        return ResponseEntity.badRequest()
                .body(ApiResponse.error("File size exceeds allowed limit."));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiResponse<Void>> handleIllegalArg(IllegalArgumentException ex) {

        return ResponseEntity.badRequest()
                .body(ApiResponse.error(ex.getMessage()));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleGeneric(Exception ex) {

        return ResponseEntity.internalServerError()
                .body(ApiResponse.error("An unexpected error occurred. Please try again."));
    }

}
