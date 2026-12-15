package com.tamsen.rfidreport.service;
import com.tamsen.rfidreport.dto.AssessmentPagedResponse;
import com.tamsen.rfidreport.dto.CreateSessionRequest;
import com.tamsen.rfidreport.enums.AuditAction;
import com.tamsen.rfidreport.enums.SessionStatus;
import com.tamsen.rfidreport.exception.SessionNotFoundException;
import com.tamsen.rfidreport.model.Session;
import com.tamsen.rfidreport.repository.SessionRepository;
import com.tamsen.rfidreport.util.CodeGeneratorUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
@Service
@RequiredArgsConstructor
@Slf4j
public class SessionService {

    private final SessionRepository sessionRepository;
    private final RecurringDeliveryScheduleService recurringScheduleService;
    private final AssessmentAuditLogService auditLogService;


    @Transactional
    public Session createSession(CreateSessionRequest req) {
        validateRecurringFields(req);

        String code = generateSessionCode();

        Session session = Session.builder()
                .sessionName(req.getSessionName())
                .sessionCode(code)
                .description(req.getDescription())
                .sessionDate(req.getSessionDate())
                .startTime(req.getStartTime())
                .endTime(req.getEndTime())
                .location(req.getLocation())
                .maximumParticipants(req.getMaximumParticipants())
                .registrationStartDate(req.getRegistrationStartDate())
                .registrationEndDate(req.getRegistrationEndDate())
                .assessmentDurationMinutes(req.getAssessmentDurationMinutes())
                .passingPercentage(req.getPassingPercentage())
                .allowLateAttendance(req.getAllowLateAttendance() != null ? req.getAllowLateAttendance() : false)
                .createdBy(req.getCreatedBy())
                .isRecurring(req.getIsRecurring() != null ? req.getIsRecurring() : false)
                .recurrenceIntervalDays(req.getRecurrenceIntervalDays())
                .recurrenceEndDate(req.getRecurrenceEndDate())
                .stopOnPass(req.getStopOnPass() != null ? req.getStopOnPass() : true)
                .build();

        session = sessionRepository.save(session);
        auditLogService.log(AuditAction.SESSION_CREATED, "SESSION", session.getId(),
                "Session created: " + req.getSessionName(), req.getCreatedBy());
        log.info("[SESSION] Created id={} code={}", session.getId(), code);
        return session;
    }

    @Transactional
    public Session updateSession(Long id, CreateSessionRequest req) {
        Session existing = sessionRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Session not found with id: " + id));

        validateRecurringFields(req);

        // Detect recurrence being DISABLED (true → false)
        boolean wasRecurring = Boolean.TRUE.equals(existing.getIsRecurring());
        boolean isNowRecurring = Boolean.TRUE.equals(req.getIsRecurring());
        boolean recurrenceBeingDisabled = wasRecurring && !isNowRecurring;

        // Status check: allow update if DRAFT/PUBLISHED, OR if only recurring fields are changing
        SessionStatus status = existing.getSessionStatus();
        boolean onlyRecurringChanging = isOnlyRecurringFieldsChanging(existing, req);

        if (!onlyRecurringChanging) {
            if (status != SessionStatus.DRAFT && status != SessionStatus.PUBLISHED) {
                throw new RuntimeException("Cannot update a session that is ACTIVE or COMPLETED.");
            }
        } else {
            if (status == SessionStatus.COMPLETED || status == SessionStatus.CANCELLED) {
                throw new RuntimeException("Cannot update a completed or cancelled session.");
            }
        }

        // Map all fields
        if (req.getSessionName() != null) existing.setSessionName(req.getSessionName());
        if (req.getDescription() != null) existing.setDescription(req.getDescription());
        if (req.getSessionDate() != null) existing.setSessionDate(req.getSessionDate());
        if (req.getStartTime() != null) existing.setStartTime(req.getStartTime());
        if (req.getEndTime() != null) existing.setEndTime(req.getEndTime());
        if (req.getLocation() != null) existing.setLocation(req.getLocation());
        if (req.getMaximumParticipants() != null) existing.setMaximumParticipants(req.getMaximumParticipants());
        if (req.getRegistrationStartDate() != null) existing.setRegistrationStartDate(req.getRegistrationStartDate());
        if (req.getRegistrationEndDate() != null) existing.setRegistrationEndDate(req.getRegistrationEndDate());
        if (req.getAssessmentDurationMinutes() != null) existing.setAssessmentDurationMinutes(req.getAssessmentDurationMinutes());
        if (req.getPassingPercentage() != null) existing.setPassingPercentage(req.getPassingPercentage());
        if (req.getAllowLateAttendance() != null) existing.setAllowLateAttendance(req.getAllowLateAttendance());

        // Recurring fields — always updatable
        existing.setIsRecurring(req.getIsRecurring() != null ? req.getIsRecurring() : existing.getIsRecurring());
        existing.setRecurrenceIntervalDays(req.getRecurrenceIntervalDays() != null ? req.getRecurrenceIntervalDays() : existing.getRecurrenceIntervalDays());
        existing.setRecurrenceEndDate(req.getRecurrenceEndDate());
        existing.setStopOnPass(req.getStopOnPass() != null ? req.getStopOnPass() : existing.getStopOnPass());

        // Spec C.1: if disabling recurrence, IMMEDIATELY stop all ACTIVE schedules (synchronous)
        if (recurrenceBeingDisabled) {
            recurringScheduleService.stopAllActiveForSession(id);
            log.info("[SESSION] Recurrence disabled for session {} — stopped all active schedules", id);
        }

        existing = sessionRepository.save(existing);
        auditLogService.log(AuditAction.SESSION_UPDATED, "SESSION", id,
                "Session updated: " + existing.getSessionName(), req.getCreatedBy());
        return existing;
    }

    @Transactional(readOnly = true)
    public Session findById(Long id) {
        return sessionRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Session not found with id: " + id));
    }

    @Transactional(readOnly = true)
    public Session findByCode(String code) {
        return sessionRepository.findBySessionCode(code)
                .orElseThrow(() -> new RuntimeException("Session not found with code: " + code));
    }

    @Transactional(readOnly = true)
    public AssessmentPagedResponse<Session> searchSessions(SessionStatus status, java.time.LocalDate fromDate,
                                                           java.time.LocalDate toDate, String keyword, PageRequest pageable) {
        Page<Session> page = sessionRepository.searchSessions(status, fromDate, toDate, keyword, pageable);
        return AssessmentPagedResponse.of(page);
    }

    @Transactional
    public Session publishSession(Long id, String performedBy) {
        Session session = findById(id);
        if (session.getSessionStatus() != SessionStatus.DRAFT) {
            throw new RuntimeException("Only DRAFT sessions can be published.");
        }
        session.setSessionStatus(SessionStatus.PUBLISHED);
        session = sessionRepository.save(session);
        auditLogService.log(AuditAction.SESSION_UPDATED, "SESSION", id, "Session published", performedBy);
        return session;
    }

    @Transactional
    public Session updateStatus(Long id, SessionStatus status, String performedBy) {
        Session session = findById(id);
        session.setSessionStatus(status);
        session = sessionRepository.save(session);
        auditLogService.log(AuditAction.SESSION_UPDATED, "SESSION", id, "Status → " + status, performedBy);
        return session;
    }

    @Transactional
    public void cancelSession(Long id, String performedBy) {
        Session session = findById(id);
        if (session.getSessionStatus() == SessionStatus.COMPLETED) {
            throw new RuntimeException("Completed sessions cannot be cancelled.");
        }
        session.setSessionStatus(SessionStatus.CANCELLED);
        sessionRepository.save(session);
        auditLogService.log(AuditAction.SESSION_CANCELLED, "SESSION", id, "Session cancelled", performedBy);
    }

    // ═══ Helpers ═══

    private void validateRecurringFields(CreateSessionRequest req) {
        if (Boolean.TRUE.equals(req.getIsRecurring())) {
            if (req.getRecurrenceIntervalDays() == null || req.getRecurrenceIntervalDays() <= 0) {
                throw new RuntimeException("recurrenceIntervalDays is required and must be positive when isRecurring is true");
            }
            if (req.getRecurrenceEndDate() == null) {
                throw new RuntimeException("recurrenceEndDate is required when isRecurring is true");
            }
        }
    }

    private boolean isOnlyRecurringFieldsChanging(Session existing, CreateSessionRequest req) {
        if (req.getSessionName() != null && !req.getSessionName().equals(existing.getSessionName())) return false;
        if (req.getDescription() != null && !req.getDescription().equals(existing.getDescription())) return false;
        if (req.getSessionDate() != null && !req.getSessionDate().equals(existing.getSessionDate())) return false;
        if (req.getStartTime() != null && !req.getStartTime().equals(existing.getStartTime())) return false;
        if (req.getEndTime() != null && !req.getEndTime().equals(existing.getEndTime())) return false;
        if (req.getLocation() != null && !req.getLocation().equals(existing.getLocation())) return false;
        if (req.getMaximumParticipants() != null && !req.getMaximumParticipants().equals(existing.getMaximumParticipants())) return false;
        if (req.getRegistrationStartDate() != null && !req.getRegistrationStartDate().equals(existing.getRegistrationStartDate())) return false;
        if (req.getRegistrationEndDate() != null && !req.getRegistrationEndDate().equals(existing.getRegistrationEndDate())) return false;
        if (req.getAssessmentDurationMinutes() != null && !req.getAssessmentDurationMinutes().equals(existing.getAssessmentDurationMinutes())) return false;
        if (req.getPassingPercentage() != null && !req.getPassingPercentage().equals(existing.getPassingPercentage())) return false;
        if (req.getAllowLateAttendance() != null && !req.getAllowLateAttendance().equals(existing.getAllowLateAttendance())) return false;
        return true;
    }

    private String generateSessionCode() {
        int year = java.time.LocalDate.now().getYear();
        long count = sessionRepository.count();
        return String.format("SES-%d-%05d", year, count + 1);
    }
}