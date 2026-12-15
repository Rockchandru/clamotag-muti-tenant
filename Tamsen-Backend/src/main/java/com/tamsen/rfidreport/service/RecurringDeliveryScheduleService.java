package com.tamsen.rfidreport.service;
import com.tamsen.rfidreport.enums.ScheduleStatus;
import com.tamsen.rfidreport.model.*;
import com.tamsen.rfidreport.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDate;
import java.util.*;

import static com.tamsen.rfidreport.enums.EmailType.ASSESSMENT_INVITATION;

/**
 * Core business logic for recurring assessment delivery.
 *
 * Enforces:
 *   - Spec A.2: nextDeliveryDate always computed live from Session, never stored as truth
 *   - Spec A.3: full scheduler processing with all 9 steps
 *   - Spec C.1: synchronous stop when recurrence disabled
 *   - Spec C.2: idempotency via pre-check + @Version optimistic locking + atomic transaction
 *   - Spec C.3: assignedAssessmentVersion frozen at creation, never re-derived
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class RecurringDeliveryScheduleService {

    private final RecurringDeliveryScheduleRepository scheduleRepository;
    private final SessionRepository sessionRepository;
    private final AssessmentRepository assessmentRepository;
    private final AssessmentAttemptRepository attemptRepository;
    private final RegistrationRepository registrationRepository;
    private final StudentRepository studentRepository;
    private final EmailQueueService emailQueueService;

    @org.springframework.beans.factory.annotation.Value("${assessment.base-url:http://localhost:5173/}")
    private String baseUrl;

    // ═══════════════════════════════════════════════════════════════
    // CREATION
    // ═══════════════════════════════════════════════════════════════

    @Transactional
    public void createScheduleForStudent(Long sessionId, Long studentId, Long registrationId) {
        if (scheduleRepository.existsBySessionIdAndStudentId(sessionId, studentId)) {
            return;
        }

        Session session = sessionRepository.findById(sessionId)
                .orElseThrow(() -> new RuntimeException("Session not found with id: " + sessionId));

        if (!Boolean.TRUE.equals(session.getIsRecurring())) {
            return;
        }

        Assessment currentAssessment = assessmentRepository
                .findBySessionIdAndIsCurrentVersionTrue(sessionId)
                .orElse(null);
        if (currentAssessment == null) {
            log.warn("[RECURRING] No current assessment for session {}, skipping schedule creation", sessionId);
            return;
        }

        Registration registration = registrationRepository.findById(registrationId)
                .orElseThrow(() -> new RuntimeException("Registration not found with id: " + registrationId));

        RecurringDeliverySchedule schedule = RecurringDeliverySchedule.builder()
                .sessionId(sessionId)
                .assessmentId(currentAssessment.getId())
                .studentId(studentId)
                .registrationId(registrationId)
                .registrationDate(registration.getRegisteredAt() != null
                        ? registration.getRegisteredAt().toLocalDate() : LocalDate.now())
                .assignedAssessmentVersion(currentAssessment.getVersion())
                .lastDeliveryDate(null)
                .status(ScheduleStatus.ACTIVE)
                .build();

        scheduleRepository.save(schedule);
        log.info("[RECURRING] Created schedule: session={} student={} version={}",
                sessionId, studentId, currentAssessment.getVersion());
    }

    @Transactional
    public void createSchedulesForAllRegisteredStudents(Long sessionId) {
        Session session = sessionRepository.findById(sessionId).orElse(null);
        if (session == null || !Boolean.TRUE.equals(session.getIsRecurring())) {
            return;
        }

        Assessment currentAssessment = assessmentRepository
                .findBySessionIdAndIsCurrentVersionTrue(sessionId).orElse(null);
        if (currentAssessment == null) {
            return;
        }

        List<Registration> registrations = registrationRepository.findBySessionId(sessionId);
        for (Registration reg : registrations) {
            if (!scheduleRepository.existsBySessionIdAndStudentId(sessionId, reg.getStudent().getId())) {
                RecurringDeliverySchedule schedule = RecurringDeliverySchedule.builder()
                        .sessionId(sessionId)
                        .assessmentId(currentAssessment.getId())
                        .studentId(reg.getStudent().getId())
                        .registrationId(reg.getId())
                        .registrationDate(reg.getRegisteredAt() != null
                                ? reg.getRegisteredAt().toLocalDate() : LocalDate.now())
                        .assignedAssessmentVersion(currentAssessment.getVersion())
                        .lastDeliveryDate(null)
                        .status(ScheduleStatus.ACTIVE)
                        .build();
                scheduleRepository.save(schedule);
            }
        }
        log.info("[RECURRING] Created schedules for all registered students in session {}", sessionId);
    }

    // ═══════════════════════════════════════════════════════════════
    // STOP
    // ═══════════════════════════════════════════════════════════════

    @Transactional
    public void stopAllActiveForSession(Long sessionId) {
        long count = scheduleRepository.countBySessionIdAndStatus(sessionId, ScheduleStatus.ACTIVE);
        if (count > 0) {
            scheduleRepository.stopAllActiveForSession(sessionId);
            log.info("[RECURRING] Stopped {} active schedules for session {}", count, sessionId);
        }
    }

    // ═══════════════════════════════════════════════════════════════
    // NEXT DELIVERY CALCULATION (spec A.2 — always live, never stored)
    // ═══════════════════════════════════════════════════════════════

    public LocalDate computeNextDeliveryDate(RecurringDeliverySchedule schedule, Session session) {
        LocalDate anchor = schedule.getLastDeliveryDate() != null
                ? schedule.getLastDeliveryDate()
                : schedule.getRegistrationDate();
        return anchor.plusDays(session.getRecurrenceIntervalDays());
    }

    // ═══════════════════════════════════════════════════════════════
    // RECURRING STATUS VIEW (for GET /api/sessions/{id}/recurring-status)
    // ═══════════════════════════════════════════════════════════════

    @Transactional(readOnly = true)
    public Map<String, Object> getRecurringStatus(Long sessionId) {
        Session session = sessionRepository.findById(sessionId)
                .orElseThrow(() -> new RuntimeException("Session not found with id: " + sessionId));

        List<RecurringDeliverySchedule> schedules = scheduleRepository.findBySessionId(sessionId);
        List<Map<String, Object>> views = new ArrayList<>();

        for (RecurringDeliverySchedule s : schedules) {
            Map<String, Object> v = new LinkedHashMap<>();
            v.put("scheduleId", s.getId());
            v.put("studentId", s.getStudentId());
            v.put("registrationId", s.getRegistrationId());
            v.put("registrationDate", s.getRegistrationDate());
            v.put("assignedAssessmentVersion", s.getAssignedAssessmentVersion());
            v.put("lastDeliveryDate", s.getLastDeliveryDate());
            v.put("status", s.getStatus().name());

            if (s.getStatus() == ScheduleStatus.ACTIVE && Boolean.TRUE.equals(session.getIsRecurring())) {
                v.put("computedNextDeliveryDate", computeNextDeliveryDate(s, session));
            } else {
                v.put("computedNextDeliveryDate", null);
            }

            registrationRepository.findById(s.getRegistrationId()).ifPresent(reg -> {
                v.put("fullName", reg.getStudent().getFullName());
                v.put("email", reg.getStudent().getEmail());
                v.put("employeeId", reg.getStudent().getEmployeeId());
            });
            views.add(v);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("sessionId", session.getId());
        result.put("sessionName", session.getSessionName());
        result.put("isRecurring", session.getIsRecurring());
        result.put("recurrenceIntervalDays", session.getRecurrenceIntervalDays());
        result.put("recurrenceEndDate", session.getRecurrenceEndDate());
        result.put("stopOnPass", session.getStopOnPass());
        result.put("totalSchedules", schedules.size());
        result.put("activeSchedules", schedules.stream().filter(x -> x.getStatus() == ScheduleStatus.ACTIVE).count());
        result.put("stoppedSchedules", schedules.stream().filter(x -> x.getStatus() == ScheduleStatus.STOPPED).count());
        result.put("schedules", views);
        return result;
    }

    // ═══════════════════════════════════════════════════════════════
    // SCHEDULER PROCESSING (spec A.3 — all 9 steps)
    // ═══════════════════════════════════════════════════════════════

    @Transactional
    public void processRecurringDeliveries() {
        List<RecurringDeliverySchedule> activeSchedules = scheduleRepository.findByStatus(ScheduleStatus.ACTIVE);
        log.info("[RECURRING_SCHEDULER] {} active schedules to evaluate", activeSchedules.size());

        int delivered = 0, skippedNotDue = 0, skippedExpired = 0;
        int skippedPassed = 0, skippedIdempotent = 0, errors = 0;
        LocalDate today = LocalDate.now();

        for (RecurringDeliverySchedule schedule : activeSchedules) {
            try {
                // Step 1: Load Session FRESH
                Session session = sessionRepository.findById(schedule.getSessionId()).orElse(null);
                if (session == null) {
                    schedule.setStatus(ScheduleStatus.STOPPED);
                    scheduleRepository.save(schedule);
                    errors++;
                    continue;
                }

                // Step 2: Confirm still recurring
                if (!Boolean.TRUE.equals(session.getIsRecurring())) {
                    schedule.setStatus(ScheduleStatus.STOPPED);
                    scheduleRepository.save(schedule);
                    skippedExpired++;
                    continue;
                }

                // Step 3: Compute nextDeliveryDate using CURRENT interval
                LocalDate nextDeliveryDate = computeNextDeliveryDate(schedule, session);

                // Step 4: Not due yet
                if (today.isBefore(nextDeliveryDate)) {
                    skippedNotDue++;
                    continue;
                }

                // Step 5: Past recurrenceEndDate
                if (session.getRecurrenceEndDate() != null && today.isAfter(session.getRecurrenceEndDate())) {
                    schedule.setStatus(ScheduleStatus.STOPPED);
                    scheduleRepository.save(schedule);
                    skippedExpired++;
                    continue;
                }

                // Step 6: stopOnPass check
                if (Boolean.TRUE.equals(session.getStopOnPass())) {
                    boolean hasPassed = checkIfStudentPassed(schedule.getAssessmentId(), schedule.getStudentId());
                    if (hasPassed) {
                        schedule.setStatus(ScheduleStatus.STOPPED);
                        scheduleRepository.save(schedule);
                        skippedPassed++;
                        continue;
                    }
                }

                // Step 7: IDEMPOTENCY GUARD — re-read fresh
                RecurringDeliverySchedule fresh = scheduleRepository.findById(schedule.getId()).orElse(null);
                if (fresh == null || fresh.getStatus() != ScheduleStatus.ACTIVE) {
                    continue;
                }
                if (today.equals(fresh.getLastDeliveryDate())) {
                    skippedIdempotent++;
                    continue;
                }

                // Step 8: ATOMIC — create attempt + queue email + update lastDeliveryDate
                deliverAssessment(fresh, session, today);
                delivered++;

            } catch (OptimisticLockingFailureException e) {
                skippedIdempotent++;
            } catch (Exception e) {
                log.error("[RECURRING_SCHEDULER] Error processing schedule {}: {}", schedule.getId(), e.getMessage(), e);
                errors++;
            }
        }

        log.info("[RECURRING_SCHEDULER] Complete: delivered={}, notDue={}, expired={}, passed={}, idempotent={}, errors={}",
                delivered, skippedNotDue, skippedExpired, skippedPassed, skippedIdempotent, errors);
    }

    private boolean checkIfStudentPassed(Long assessmentId, Long studentId) {
        Optional<AssessmentAttempt> latest = attemptRepository
                .findTopByAssessmentIdAndStudentIdOrderByStartedAtDesc(assessmentId, studentId);
        return latest.map(a -> "PASS".equalsIgnoreCase(a.getResult().name())).orElse(false);
    }

    @Transactional
    protected void deliverAssessment(RecurringDeliverySchedule schedule, Session session, LocalDate today) {
        Assessment assessment = assessmentRepository.findById(schedule.getAssessmentId())
                .orElseThrow(() -> new RuntimeException("Assigned assessment not found: " + schedule.getAssessmentId()));

        Student student = studentRepository.findById(schedule.getStudentId())
                .orElseThrow(() -> new RuntimeException("Student not found: " + schedule.getStudentId()));

        // Create single IN_PROGRESS attempt (reuses reassess pattern)
        long attemptCount = attemptRepository.countByAssessmentIdAndStudentId(assessment.getId(), student.getId());
        int nextAttemptNumber = (int) attemptCount + 1;

        AssessmentAttempt attempt = AssessmentAttempt.builder()
                .student(student)
                .assessment(assessment)
                .attemptNumber(nextAttemptNumber)
                .build();
        attempt = attemptRepository.save(attempt);

        // Queue invitation email with this assessment version's token
        String link = baseUrl + "/assessment/take"
                + "?token=" + assessment.getSecureToken()
                + "&studentId=" + student.getId()
                + "&assessmentId=" + assessment.getId();

        Map<String, String> payload = Map.of(
                "studentName", student.getFullName(),
                "sessionName", session.getSessionName(),
                "duration", assessment.getDurationMinutes().toString(),
                "assessmentLink", link
        );
        emailQueueService.queueEmail(student, ASSESSMENT_INVITATION, payload, null);

        // Update lastDeliveryDate — in same transaction as attempt + email
        schedule.setLastDeliveryDate(today);
        scheduleRepository.save(schedule);

        log.info("[RECURRING_SCHEDULER] Delivered: schedule={} student={} version={} date={}",
                schedule.getId(), schedule.getStudentId(), schedule.getAssignedAssessmentVersion(), today);
    }
}