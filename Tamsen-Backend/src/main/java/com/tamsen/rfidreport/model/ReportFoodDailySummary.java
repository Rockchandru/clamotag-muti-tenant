package com.tamsen.rfidreport.model;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**s
 * Daily rollup row for Staff Food Report.
 * One row = one employee + one date, with breakfast/lunch/dinner Y/N flags.
 * Built from SummaryService.getStaffFoodReport() — a query source
 * separate from Main-swipe punch computation, so this gets its own table.
 */
@Entity
@Table(name = "report_food_daily_summary", uniqueConstraints = @UniqueConstraint(
        name = "uq_report_food_daily_summary",
        columnNames = {"client_code", "location", "employee_id", "report_date"}
))
public class ReportFoodDailySummary {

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

    @Column(name = "place_type", length = 50)
    private String placeType;

    @Column(name = "breakfast", length = 1)
    private String breakfast = "N";

    @Column(name = "lunch", length = 1)
    private String lunch = "N";

    @Column(name = "dinner", length = 1)
    private String dinner = "N";

    @Column(name = "computed_at", nullable = false)
    private LocalDateTime computedAt = LocalDateTime.now();

    public ReportFoodDailySummary() {}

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
    public String getPlaceType() { return placeType; }
    public void setPlaceType(String placeType) { this.placeType = placeType; }
    public String getBreakfast() { return breakfast; }
    public void setBreakfast(String breakfast) { this.breakfast = breakfast; }
    public String getLunch() { return lunch; }
    public void setLunch(String lunch) { this.lunch = lunch; }
    public String getDinner() { return dinner; }
    public void setDinner(String dinner) { this.dinner = dinner; }
    public LocalDateTime getComputedAt() { return computedAt; }
    public void setComputedAt(LocalDateTime computedAt) { this.computedAt = computedAt; }
}