package com.tamsen.rfidreport.model;
import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Daily rollup row for Summary / Tower / Employee reports.
 * One row = one employee + one location + one date.
 * Built once per day (and refreshed every 15 min for "today") by
 * ReportRollupScheduler, from the existing heavy computation in
 * SummaryService.getSortedSummariesForDateAndLocation().
 * Controllers read this table with simple SELECT / GROUP BY instead
 * of re-running that computation on every request.
 */
@Entity
@Table(name = "report_daily_summary", uniqueConstraints = @UniqueConstraint(
        name = "uq_report_daily_summary",
        columnNames = {"client_code", "location", "employee_id", "report_date"}
))
public class ReportDailySummary {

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

    @Column(name = "tower_a")
    private Long towerA = 0L;

    @Column(name = "tower_b")
    private Long towerB = 0L;

    @Column(name = "tower_c")
    private Long towerC = 0L;

    @Column(name = "tower_d")
    private Long towerD = 0L;

    @Column(name = "tower_e")
    private Long towerE = 0L;

    @Column(name = "total_punch")
    private Long totalPunch = 0L;

    @Column(name = "expected_punch")
    private Long expectedPunch = 0L;

    @Column(name = "missing_punch")
    private Long missingPunch = 0L;

    @Column(name = "raw_count")
    private Long rawCount = 0L;

    @Column(name = "computed_at", nullable = false)
    private LocalDateTime computedAt = LocalDateTime.now();

    public ReportDailySummary() {}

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
    public Long getTowerA() { return towerA; }
    public void setTowerA(Long towerA) { this.towerA = towerA; }
    public Long getTowerB() { return towerB; }
    public void setTowerB(Long towerB) { this.towerB = towerB; }
    public Long getTowerC() { return towerC; }
    public void setTowerC(Long towerC) { this.towerC = towerC; }
    public Long getTowerD() { return towerD; }
    public void setTowerD(Long towerD) { this.towerD = towerD; }
    public Long getTowerE() { return towerE; }
    public void setTowerE(Long towerE) { this.towerE = towerE; }
    public Long getTotalPunch() { return totalPunch; }
    public void setTotalPunch(Long totalPunch) { this.totalPunch = totalPunch; }
    public Long getExpectedPunch() { return expectedPunch; }
    public void setExpectedPunch(Long expectedPunch) { this.expectedPunch = expectedPunch; }
    public Long getMissingPunch() { return missingPunch; }
    public void setMissingPunch(Long missingPunch) { this.missingPunch = missingPunch; }
    public Long getRawCount() { return rawCount; }
    public void setRawCount(Long rawCount) { this.rawCount = rawCount; }
    public LocalDateTime getComputedAt() { return computedAt; }
    public void setComputedAt(LocalDateTime computedAt) { this.computedAt = computedAt; }
}