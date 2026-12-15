package com.tamsen.rfidreport.service;
import com.tamsen.rfidreport.dto.AttendanceResponse;
import com.tamsen.rfidreport.dto.MarkAttendanceRequest;
import com.tamsen.rfidreport.enums.AttendanceStatus;
import com.tamsen.rfidreport.enums.AuditAction;
import com.tamsen.rfidreport.exception.AttendanceNotFoundException;
import com.tamsen.rfidreport.exception.RegistrationNotFoundException;
import com.tamsen.rfidreport.exception.SessionNotFoundException;
import com.tamsen.rfidreport.exception.StudentNotFoundException;
import com.tamsen.rfidreport.model.Attendance;
import com.tamsen.rfidreport.model.Registration;
import com.tamsen.rfidreport.model.Session;
import com.tamsen.rfidreport.model.Student;
import com.tamsen.rfidreport.repository.AttendanceRepository;
import com.tamsen.rfidreport.repository.RegistrationRepository;
import com.tamsen.rfidreport.repository.SessionRepository;
import com.tamsen.rfidreport.repository.StudentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Manages attendance for all registered students in a session.
 *
 * Rules:
 *  - PRESENT  → can take assessment
 *  - LATE     → can take assessment only if session.allowLateAttendance = true
 *  - ABSENT   → assessment blocked
 *  - All attendance must be marked before the inspector can activate the assessment
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AttendanceService {

    private final AttendanceRepository attendanceRepository;
    private final RegistrationRepository registrationRepository; // <-- ADD this field if missing
    private final StudentRepository studentRepository;
    private final SessionRepository sessionRepository;

    /**
     * POST /api/attendance — mark or update attendance for one student.
     * Creates a new row if none exists for (student, session); otherwise updates it.
     */
    @Transactional
    public Attendance markAttendance(MarkAttendanceRequest request) {
        Student student = studentRepository.findById(request.getStudentId())
                .orElseThrow(() -> new SessionNotFoundException(
                        "Student not found with id: " + request.getStudentId()));

        Session session = sessionRepository.findById(request.getSessionId())
                .orElseThrow(() -> new SessionNotFoundException(
                        "Session not found with id: " + request.getSessionId()));

        boolean isRegistered = registrationRepository
                .existsByStudentIdAndSessionId(student.getId(), session.getId());
        if (!isRegistered) {
            throw new RegistrationNotFoundException("Student is not registered for this session.");
        }

        Attendance attendance = attendanceRepository
                .findByStudentIdAndSessionId(student.getId(), session.getId())
                .orElseGet(() -> Attendance.builder()
                        .student(student)
                        .session(session)
                        .build());

        attendance.setAttendanceStatus(request.getAttendanceStatus());
        attendance.setRemarks(request.getRemarks());
        attendance.setMarkedBy(request.getMarkedBy());

        return attendanceRepository.save(attendance);
    }

    /**
     * POST /api/attendance/bulk — mark attendance for multiple students.
     */
    @Transactional
    public void bulkMarkAttendance(List<MarkAttendanceRequest> requests) {
        for (MarkAttendanceRequest request : requests) {
            markAttendance(request);
        }
    }

    /**
     * GET /api/attendance/session/{sessionId}
     *
     * FIX: Build the list from the SESSION ROSTER (registrations),
     * not from the attendance table alone.
     *
     * BEFORE: only students who already had a row in `attendance` (i.e.
     * already marked at least once) showed up. A freshly registered,
     * not-yet-marked student had NO row in `attendance` at all, so this
     * method silently returned [] whenever nobody had been marked yet.
     *
     * AFTER: every registered student appears — attendanceStatus is the
     * real value if marked, or null if not yet marked. This matches what
     * the frontend (SessionAttendance.tsx) already expects: it treats a
     * null/missing attendanceStatus as "unmarked" in its own summary calc.
     */
    @Transactional(readOnly = true)
    public List<AttendanceResponse> getAttendanceBySession(Long sessionId) {

        List<Registration> registrations = registrationRepository.findBySessionId(sessionId);
        if (registrations.isEmpty()) {
            return List.of();
        }

        List<Attendance> existingAttendance = attendanceRepository.findBySessionId(sessionId);
        Map<Long, Attendance> markedByStudentId = existingAttendance.stream()
                .collect(Collectors.toMap(a -> a.getStudent().getId(), a -> a));

        String sessionCode = registrations.get(0).getSession() != null
                ? registrations.get(0).getSession().getSessionCode()
                : null;

        return registrations.stream()
                .map(reg -> {
                    Student student = reg.getStudent();
                    Attendance existing = markedByStudentId.get(student.getId());
                    return AttendanceResponse.fromRoster(student, sessionId, sessionCode, existing);
                })
                .collect(Collectors.toList());
    }

    /**
     * GET /api/attendance/session/{sessionId}/student/{studentId}
     */
    @Transactional(readOnly = true)
    public Attendance getAttendance(Long studentId, Long sessionId) {
        return attendanceRepository.findByStudentIdAndSessionId(studentId, sessionId)
                .orElseThrow(() -> new AttendanceNotFoundException(
                        "Attendance not found for studentId=" + studentId + " sessionId=" + sessionId));
    }

    /**
     * GET /api/attendance/session/{sessionId}/summary — count by status.
     */
    @Transactional(readOnly = true)
    public long countBySessionAndStatus(Long sessionId, AttendanceStatus status) {
        return attendanceRepository.countBySessionIdAndStatus(sessionId, status);
    }

    /**
     * Registered students with no attendance row yet.
     */
    @Transactional(readOnly = true)
    public long countUnmarkedAttendance(Long sessionId) {
        return attendanceRepository.countUnmarkedAttendance(sessionId);
    }

    /**
     * GET /api/attendance/session/{sessionId}/student/{studentId}/eligible
     * PRESENT -> eligible. LATE -> eligible only if session.allowLateAttendance.
     * ABSENT or unmarked -> not eligible.
     */
    @Transactional(readOnly = true)
    public boolean isEligibleForAssessment(Long studentId, Long sessionId) {
        return attendanceRepository.findByStudentIdAndSessionId(studentId, sessionId)
                .map(att -> {
                    if (att.getAttendanceStatus() == AttendanceStatus.PRESENT) {
                        return true;
                    }
                    if (att.getAttendanceStatus() == AttendanceStatus.LATE) {
                        Session session = att.getSession();
                        return session != null && Boolean.TRUE.equals(session.getAllowLateAttendance());
                    }
                    return false;
                })
                .orElse(false);
    }
}