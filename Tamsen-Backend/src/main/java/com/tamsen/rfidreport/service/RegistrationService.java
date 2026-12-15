package com.tamsen.rfidreport.service;
import com.tamsen.rfidreport.dto.StudentRegistrationRequest;
import com.tamsen.rfidreport.enums.AuditAction;
import com.tamsen.rfidreport.enums.EmailType;
import com.tamsen.rfidreport.enums.SessionStatus;
import com.tamsen.rfidreport.exception.*;
import com.tamsen.rfidreport.model.Assessment;
import com.tamsen.rfidreport.model.Registration;
import com.tamsen.rfidreport.model.Session;
import com.tamsen.rfidreport.model.Student;
import com.tamsen.rfidreport.repository.AssessmentRepository;
import com.tamsen.rfidreport.repository.RegistrationRepository;
import com.tamsen.rfidreport.repository.SessionRepository;
import com.tamsen.rfidreport.repository.StudentRepository;
import com.tamsen.rfidreport.util.CodeGeneratorUtil;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;

import static com.tamsen.rfidreport.enums.EmailType.REGISTRATION_CONFIRMATION;

/**
 * Handles student self-registration for a session.
 *
 * Validations (server-side — never trust frontend):
 *   1. Registration date window check
 *   2. Duplicate email per session
 *   3. Session capacity check
 *   4. Duplicate employee ID per session (BUG FIX #13: DB query, not in-memory scan)
 *   5. Email format — handled by @Email on DTO
 */


@Service
@RequiredArgsConstructor
@Slf4j
public class RegistrationService {

    private final RegistrationRepository registrationRepository;
    private final SessionRepository sessionRepository;
    private final StudentRepository studentRepository;
    private final AssessmentRepository assessmentRepository;
    private final EmailQueueService emailQueueService;
    private final RecurringDeliveryScheduleService recurringScheduleService;
    private final AssessmentAuditLogService auditLogService;
    private final ObjectMapper objectMapper;

    @Transactional
    public Registration register(StudentRegistrationRequest req) {
        Session session = sessionRepository.findById(req.getSessionId())
                .orElseThrow(() -> new RuntimeException("Session not found with id: " + req.getSessionId()));

        // Validate session is published and registration is open
        if (session.getSessionStatus() != SessionStatus.PUBLISHED
                && session.getSessionStatus() != SessionStatus.ACTIVE) {
            throw new RuntimeException("Session is not open for registration.");
        }

        LocalDateTime now = LocalDateTime.now();
        if (now.toLocalDate().isAfter(session.getRegistrationEndDate())) {
            throw new RuntimeException("Registration period has ended.");
        }

        // Check capacity
        long currentCount = registrationRepository.countBySessionId(req.getSessionId());
        if (currentCount >= session.getMaximumParticipants()) {
            throw new RuntimeException("Session capacity reached.");
        }

        // Duplicate email check
        if (registrationRepository.existsByStudentEmailAndSessionId(req.getEmail(), req.getSessionId())) {
            throw new RuntimeException("Registration already exists with this email.");
        }

        // Duplicate employee ID check
        if (req.getEmployeeId() != null && !req.getEmployeeId().isBlank()) {
            if (registrationRepository.existsBySessionIdAndEmployeeId(req.getSessionId(), req.getEmployeeId())) {
                throw new RuntimeException("Registration already exists with this Employee ID.");
            }
        }

        // Upsert student
        Student student = studentRepository.findByEmail(req.getEmail())
                .orElseGet(() -> Student.builder().build());
        student.setFullName(req.getFullName());
        student.setEmail(req.getEmail());
        if (req.getMobileNumber() != null) student.setMobileNumber(req.getMobileNumber());
        if (req.getEmployeeId() != null) student.setEmployeeId(req.getEmployeeId());
        student = studentRepository.save(student);

        // Build registration code
        long count = registrationRepository.count();
        String regCode = String.format("REG-%d", count + 1);

        // Serialize form data
        String formDataJson = null;
        try {
            formDataJson = objectMapper.writeValueAsString(req.getFormData());
        } catch (Exception e) {
            formDataJson = "{}";
        }

        Registration registration = Registration.builder()
                .student(student)
                .session(session)
                .registrationCode(regCode)
                .formDataJson(formDataJson)
                .build();
        registration = registrationRepository.save(registration);

        // Queue registration confirmation email
        try {
            Map<String, String> payload = Map.of(
                    "studentName", student.getFullName(),
                    "sessionName", session.getSessionName(),
                    "sessionDate", session.getSessionDate().toString(),
                    "location", session.getLocation(),
                    "registrationId", registration.getRegistrationCode()
            );
            emailQueueService.queueEmail(student, REGISTRATION_CONFIRMATION, payload, null);
        } catch (Exception e) {
            log.warn("[REGISTRATION] Failed to queue confirmation email: {}", e.getMessage());
        }

        // NEW: create recurring schedule if session is recurring AND assessment is already active
        if (Boolean.TRUE.equals(session.getIsRecurring())) {
            Optional<Assessment> activeAssessment = assessmentRepository
                    .findBySessionIdAndIsCurrentVersionTrue(session.getId());
            if (activeAssessment.isPresent()
                    && "ACTIVE".equalsIgnoreCase(activeAssessment.get().getAssessmentStatus().name())) {
                recurringScheduleService.createScheduleForStudent(
                        session.getId(), student.getId(), registration.getId());
            }
        }

        auditLogService.log(AuditAction.REGISTRATION_CREATED, "REGISTRATION", registration.getId(),
                "Student " + req.getEmail() + " registered for " + session.getSessionCode(), "SYSTEM");
        log.info("[REGISTRATION] Created id={} code={} student={}", registration.getId(), regCode, req.getEmail());
        return registration;
    }

    @Transactional(readOnly = true)
    public Registration findById(Long id) {
        return registrationRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Registration not found with id: " + id));
    }

    @Transactional(readOnly = true)
    public Page<Registration> getRegistrationsBySession(Long sessionId, Pageable pageable) {
        return registrationRepository.findBySessionId(sessionId, pageable);
    }
}