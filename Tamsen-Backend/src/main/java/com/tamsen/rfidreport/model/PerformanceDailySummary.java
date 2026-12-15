package com.tamsen.rfidreport.model;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Daily rollup for the Top / Low Performing Staff and Role Compliance cards.
 * One row = one employee + one client + one date — a pure materialization of
 * PerformanceService.buildPerformanceList()'s per-day arithmetic, so range
 * reads reproduce the current window computation exactly by summing rows.
 *
 * DDL (performance_daily) is applied OUT-OF-BAND (ddl-auto=none); see
 * report.md §15.3. Main is never written by this feature.
 */
@Entity
@Table(name = "performance_daily", uniqueConstraints = @UniqueConstraint(
        name = "uq_perfdaily_client_emp_date",
        columnNames = {"client_code", "employee_no", "performance_date"}
))
public class PerformanceDailySummary {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "client_code", nullable = false, length = 64)
    private String clientCode;

    @Column(name = "employee_no", nullable = false, length = 50)
    private String employeeNo;

    @Column(name = "performance_date", nullable = false)
    private LocalDate performanceDate;

    @Column(name = "name", length = 200)
    private String name;

    @Column(name = "designation", length = 200)
    private String designation;

    @Column(name = "location", length = 100)
    private String location;

    @Column(name = "interval_minutes", nullable = false)
    private Long intervalMinutes;

    @Column(name = "present_flag", nullable = false)
    private boolean presentFlag;

    @Column(name = "actual_punch", nullable = false)
    private Long actualPunch = 0L;

    @Column(name = "expected_punch", nullable = false)
    private Long expectedPunch = 1L;

    @Column(name = "computed_at", nullable = false)
    private LocalDateTime computedAt = LocalDateTime.now();

    @Version
    @Column(name = "version", nullable = false)
    private Long version = 0L;

    public PerformanceDailySummary() {}

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getClientCode() { return clientCode; }
    public void setClientCode(String clientCode) { this.clientCode = clientCode; }
    public String getEmployeeNo() { return employeeNo; }
    public void setEmployeeNo(String employeeNo) { this.employeeNo = employeeNo; }
    public LocalDate getPerformanceDate() { return performanceDate; }
    public void setPerformanceDate(LocalDate performanceDate) { this.performanceDate = performanceDate; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getDesignation() { return designation; }
    public void setDesignation(String designation) { this.designation = designation; }
    public String getLocation() { return location; }
    public void setLocation(String location) { this.location = location; }
    public Long getIntervalMinutes() { return intervalMinutes; }
    public void setIntervalMinutes(Long intervalMinutes) { this.intervalMinutes = intervalMinutes; }
    public boolean isPresentFlag() { return presentFlag; }
    public void setPresentFlag(boolean presentFlag) { this.presentFlag = presentFlag; }
    public Long getActualPunch() { return actualPunch; }
    public void setActualPunch(Long actualPunch) { this.actualPunch = actualPunch; }
    public Long getExpectedPunch() { return expectedPunch; }
    public void setExpectedPunch(Long expectedPunch) { this.expectedPunch = expectedPunch; }
    public LocalDateTime getComputedAt() { return computedAt; }
    public void setComputedAt(LocalDateTime computedAt) { this.computedAt = computedAt; }
    public Long getVersion() { return version; }
    public void setVersion(Long version) { this.version = version; }
}