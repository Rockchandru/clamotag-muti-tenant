package com.tamsen.rfidreport.model;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Daily rollup row for Room Report and Designation Room Report (both share
 * this table since the row-shape is identical: employee + room + date).
 * One row = one employee + one room + one date, with all in/out pair-rows
 * for that day already SUMmed (totalMinutes, actualPunch) and MIN/MAX'd
 * (first/last punch times). Built by RoomReportRollupService from the
 * existing SummaryService.getRoomSummaryForEmployeeShiftAware() computation.
 */
@Entity
@Table(name = "report_room_daily_summary", uniqueConstraints = @UniqueConstraint(
        name = "uq_report_room_daily_summary",
        columnNames = {"client_code", "location", "employee_id", "room_no", "report_date"}
))
public class ReportRoomDailySummary {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "client_code", nullable = false, length = 50)
    private String clientCode;

    @Column(name = "location", nullable = false, length = 100)
    private String location;

    @Column(name = "report_date", nullable = false)
    private LocalDate reportDate;

    @Column(name = "employee_id", nullable = false, length = 50)
    private String employeeId;

    @Column(name = "employee_name", length = 200)
    private String employeeName;

    @Column(name = "designation", length = 200)
    private String designation;

    @Column(name = "room_no", nullable = false, length = 50)
    private String roomNo;

    @Column(name = "first_punch")
    private LocalDateTime firstPunch;

    @Column(name = "last_punch")
    private LocalDateTime lastPunch;

    @Column(name = "all_punch")
    private Long allPunch = 0L;

    @Column(name = "actual_punch")
    private Long actualPunch = 0L;

    @Column(name = "total_minutes")
    private Long totalMinutes = 0L;

    @Column(name = "expected_punch")
    private Long expectedPunch = 0L;

    @Column(name = "interval_minutes")
    private Long intervalMinutes = 0L;

    @Column(name = "computed_at", nullable = false)
    private LocalDateTime computedAt = LocalDateTime.now();

    public ReportRoomDailySummary() {}

    // ── getters / setters ──
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getClientCode() { return clientCode; }
    public void setClientCode(String clientCode) { this.clientCode = clientCode; }
    public String getLocation() { return location; }
    public void setLocation(String location) { this.location = location; }
    public LocalDate getReportDate() { return reportDate; }
    public void setReportDate(LocalDate reportDate) { this.reportDate = reportDate; }
    public String getEmployeeId() { return employeeId; }
    public void setEmployeeId(String employeeId) { this.employeeId = employeeId; }
    public String getEmployeeName() { return employeeName; }
    public void setEmployeeName(String employeeName) { this.employeeName = employeeName; }
    public String getDesignation() { return designation; }
    public void setDesignation(String designation) { this.designation = designation; }
    public String getRoomNo() { return roomNo; }
    public void setRoomNo(String roomNo) { this.roomNo = roomNo; }
    public LocalDateTime getFirstPunch() { return firstPunch; }
    public void setFirstPunch(LocalDateTime firstPunch) { this.firstPunch = firstPunch; }
    public LocalDateTime getLastPunch() { return lastPunch; }
    public void setLastPunch(LocalDateTime lastPunch) { this.lastPunch = lastPunch; }
    public Long getAllPunch() { return allPunch; }
    public void setAllPunch(Long allPunch) { this.allPunch = allPunch; }
    public Long getActualPunch() { return actualPunch; }
    public void setActualPunch(Long actualPunch) { this.actualPunch = actualPunch; }
    public Long getTotalMinutes() { return totalMinutes; }
    public void setTotalMinutes(Long totalMinutes) { this.totalMinutes = totalMinutes; }
    public Long getExpectedPunch() { return expectedPunch; }
    public void setExpectedPunch(Long expectedPunch) { this.expectedPunch = expectedPunch; }
    public Long getIntervalMinutes() { return intervalMinutes; }
    public void setIntervalMinutes(Long intervalMinutes) { this.intervalMinutes = intervalMinutes; }
    public LocalDateTime getComputedAt() { return computedAt; }
    public void setComputedAt(LocalDateTime computedAt) { this.computedAt = computedAt; }
}