package com.tamsen.rfidreport.dto;

import java.time.LocalDateTime;

/**
 * Result row of a date-range aggregation query against
 * report_room_daily_summary. Used both by Room Report (custom date range)
 * and Designation Room Report (designation-filtered) — SUMs
 * totalMinutes/actualPunch across every day in range, per employee+room.
 * Constructor param order MUST match the SELECT column order in the
 * JPQL queries inside ReportRoomDailySummaryRepository.
 */
public class RoomRollupAggregateRow {

    private String clientCode;
    private String employeeId;
    private String employeeName;
    private String designation;
    private String roomNo;
    private LocalDateTime firstPunch;
    private LocalDateTime lastPunch;
    private Long allPunch;
    private Long actualPunch;
    private Long totalMinutes;
    private Long expectedPunch;
    private Long intervalMinutes;

    public RoomRollupAggregateRow(String clientCode, String employeeId, String employeeName, String designation, String roomNo,
                                  LocalDateTime firstPunch, LocalDateTime lastPunch,
                                  Long allPunch, Long actualPunch, Long totalMinutes,
                                  Long expectedPunch, Long intervalMinutes) {
        this.clientCode = clientCode;
        this.employeeId = employeeId;
        this.employeeName = employeeName;
        this.designation = designation;
        this.roomNo = roomNo;
        this.firstPunch = firstPunch;
        this.lastPunch = lastPunch;
        this.allPunch = allPunch == null ? 0L : allPunch;
        this.actualPunch = actualPunch == null ? 0L : actualPunch;
        this.totalMinutes = totalMinutes == null ? 0L : totalMinutes;
        this.expectedPunch = expectedPunch == null ? 0L : expectedPunch;
        this.intervalMinutes = intervalMinutes == null ? 0L : intervalMinutes;
    }

    public String getClientCode() { return clientCode; }
    public String getEmployeeId() { return employeeId; }
    public String getEmployeeName() { return employeeName; }
    public String getDesignation() { return designation; }
    public String getRoomNo() { return roomNo; }
    public LocalDateTime getFirstPunch() { return firstPunch; }
    public LocalDateTime getLastPunch() { return lastPunch; }
    public Long getAllPunch() { return allPunch; }
    public Long getActualPunch() { return actualPunch; }
    public Long getTotalMinutes() { return totalMinutes; }
    public Long getExpectedPunch() { return expectedPunch; }
    public Long getIntervalMinutes() { return intervalMinutes; }
}
