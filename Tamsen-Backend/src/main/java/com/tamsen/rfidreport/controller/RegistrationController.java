package com.tamsen.rfidreport.controller;
import com.tamsen.rfidreport.dto.ApiResponse;
import com.tamsen.rfidreport.dto.AssessmentPagedResponse;
import com.tamsen.rfidreport.dto.RegistrationResponse;
import com.tamsen.rfidreport.dto.StudentRegistrationRequest;
import com.tamsen.rfidreport.model.Registration;
import com.tamsen.rfidreport.service.RegistrationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Student Registration API
 * Base path: /api/registrations
 *
 * FIX (Issue 2): All endpoints now return RegistrationResponse DTO.
 * Previously raw Registration entity was returned — @JsonIgnore on
 * registration.student caused fullName and email to be null/missing.
 * Now returns flattened student info + parsed formData map.
 */
@RestController
@RequestMapping("/api/registrations")
@RequiredArgsConstructor
@Slf4j
public class RegistrationController {

    private final RegistrationService registrationService;

    /** POST /api/registrations — student self-registration */
    @PostMapping
    public ResponseEntity<ApiResponse<RegistrationResponse>> register(
            @Valid @RequestBody StudentRegistrationRequest request) {
        log.info("[API] POST /api/registrations email={} sessionId={}",
                request.getEmail(), request.getSessionId());
        Registration reg = registrationService.register(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Registration submitted successfully.",
                        RegistrationResponse.from(reg)));
    }

    /** GET /api/registrations/{id} */
    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<RegistrationResponse>> getRegistration(
            @PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success("Success.",
                RegistrationResponse.from(registrationService.findById(id))));
    }

    /**
     * GET /api/registrations/session/{sessionId}
     * Returns: registrationCode, fullName, email, employeeId, formData (parsed map)
     */
    @GetMapping("/session/{sessionId}")
    public ResponseEntity<ApiResponse<AssessmentPagedResponse<RegistrationResponse>>> getBySession(
            @PathVariable Long sessionId,
            @RequestParam(defaultValue = "0")  int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "registeredAt,desc") String sort) {

        String[] parts = sort.split(",");
        Sort.Direction dir = parts.length > 1 && parts[1].equalsIgnoreCase("asc")
                ? Sort.Direction.ASC : Sort.Direction.DESC;
        var pageable = PageRequest.of(page, size, Sort.by(dir, parts[0]));

        Page<Registration> rawPage =
                registrationService.getRegistrationsBySession(sessionId, pageable);

        List<RegistrationResponse> dtoList = rawPage.getContent()
                .stream()
                .map(RegistrationResponse::from)
                .collect(Collectors.toList());

        Page<RegistrationResponse> dtoPage =
                new PageImpl<>(dtoList, pageable, rawPage.getTotalElements());

        return ResponseEntity.ok(ApiResponse.success("Success.",
                AssessmentPagedResponse.of(dtoPage)));
    }
}
