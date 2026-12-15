package com.tamsen.rfidreport.model;
import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Daily rollup for Non-Punching Report.
 * One row = one employee who had ZERO valid punches on that date+location.
 * Built from NameMappingRepository.getNonPunchingEmployees() — a query
 * source completely separate from the Main summary computation, so this
 * gets its own table rather than reusing report_daily_summary.
 */
@Entity
@Table(name = "report_nonpunch_daily_summary", uniqueConstraints = @UniqueConstraint(
        name = "uq_report_nonpunch_daily_summary",
        columnNames = {"client_code", "location", "employee_id", "report_date"}
))
public class ReportNonPunchDailySummary {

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

    @Column(name = "computed_at", nullable = false)
    private LocalDateTime computedAt = LocalDateTime.now();

    public ReportNonPunchDailySummary() {}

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
    public LocalDateTime getComputedAt() { return computedAt; }
    public void setComputedAt(LocalDateTime computedAt) { this.computedAt = computedAt; }
}