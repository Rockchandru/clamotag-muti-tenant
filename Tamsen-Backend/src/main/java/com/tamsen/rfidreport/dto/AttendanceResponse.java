package com.tamsen.rfidreport.dto;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.tamsen.rfidreport.model.Attendance;
import com.tamsen.rfidreport.model.Student;
import lombok.*;
import java.time.LocalDateTime;

/**
 * Attendance response DTO.
 *
 * Flattens Student + Session directly onto the response so:
 *  - no @JsonIgnore on the entity hides data
 *  - no lazy-proxy (ByteBuddyInterceptor) serialization crash
 *
 * Represents TWO possible states:
 *  1) An ALREADY-MARKED attendance row      -> id, attendanceStatus, markedBy set
 *  2) A REGISTERED-BUT-NOT-YET-MARKED student -> id = null, attendanceStatus = null
 *     (this is what makes the roster show every registered student,
 *      not just the ones already marked)
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public class AttendanceResponse {

    private Long id;                    // null if not yet marked

    private Long studentId;
    private String fullName;
    private String email;
    private String mobileNumber;
    private String employeeId;

    private Long sessionId;
    private String sessionCode;

    private String attendanceStatus;    // null if not yet marked
    private String markedBy;
    private String remarks;
    private LocalDateTime updatedAt;

    /**
     * Build from an existing Attendance row (student already marked).
     * Used by: mark single (4.1), get-by-student (4.4), and internally
     * by fromRoster() when a match is found.
     */
    public static AttendanceResponse from(Attendance att) {
        AttendanceResponse dto = new AttendanceResponse();
        dto.setId(att.getId());

        Student student = att.getStudent();
        if (student != null) {
            dto.setStudentId(student.getId());
            dto.setFullName(student.getFullName());
            dto.setEmail(student.getEmail());
            dto.setMobileNumber(student.getMobileNumber());
            dto.setEmployeeId(student.getEmployeeId());
        }

        if (att.getSession() != null) {
            dto.setSessionId(att.getSession().getId());
            dto.setSessionCode(att.getSession().getSessionCode());
        }

        dto.setAttendanceStatus(att.getAttendanceStatus() != null
                ? att.getAttendanceStatus().name() : null);
        dto.setMarkedBy(att.getMarkedBy());
        dto.setRemarks(att.getRemarks());
        dto.setUpdatedAt(att.getUpdatedAt());
        return dto;
    }

    /**
     * Build a roster row from a registered Student + optional existing Attendance.
     * Used by: GET /api/attendance/session/{sessionId} (API 4.3) so that
     * unmarked students still appear in the list.
     */
    public static AttendanceResponse fromRoster(Student student, Long sessionId,
                                                String sessionCode, Attendance att) {
        if (att != null) {
            return from(att);
        }

        AttendanceResponse dto = new AttendanceResponse();
        dto.setId(null);
        dto.setStudentId(student.getId());
        dto.setFullName(student.getFullName());
        dto.setEmail(student.getEmail());
        dto.setMobileNumber(student.getMobileNumber());
        dto.setEmployeeId(student.getEmployeeId());

        dto.setSessionId(sessionId);
        dto.setSessionCode(sessionCode);

        dto.setAttendanceStatus(null);
        dto.setMarkedBy(null);
        dto.setRemarks(null);
        dto.setUpdatedAt(null);
        return dto;
    }
}