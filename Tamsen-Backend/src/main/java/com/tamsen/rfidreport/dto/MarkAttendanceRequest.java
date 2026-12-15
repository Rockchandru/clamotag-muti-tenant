package com.tamsen.rfidreport.dto;


import com.tamsen.rfidreport.enums.AttendanceStatus;
import jakarta.validation.constraints.NotNull;
import lombok.*;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class MarkAttendanceRequest {

    @NotNull(message = "Student ID is required")
    private Long studentId;

    @NotNull(message = "Session ID is required")
    private Long sessionId;

    @NotNull(message = "Attendance status is required")
    private AttendanceStatus attendanceStatus;

    private String remarks;
    private String markedBy;
}
