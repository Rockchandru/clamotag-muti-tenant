package com.tamsen.rfidreport.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * DTO for Staff Role-Based Compliance API response.
 *
 * FIX: compliancePercent and avgPerformanceScore are always rounded to
 *      2 decimal places so the frontend never receives scientific notation.
 */
public class RoleComplianceDTO {

    private String designation;
    private int totalEmployees;
    private int compliantEmployees;
    private int nonCompliantEmployees;
    private double compliancePercent;
    private double avgPerformanceScore;
    private long intervalMinutes;

    // ---- constructors ----

    public RoleComplianceDTO() {}

    public RoleComplianceDTO(String designation, int totalEmployees,
                             int compliantEmployees, double avgPerformanceScore,
                             long intervalMinutes) {
        this.designation           = designation;
        this.totalEmployees        = totalEmployees;
        this.compliantEmployees    = compliantEmployees;
        this.nonCompliantEmployees = totalEmployees - compliantEmployees;
        this.compliancePercent     = round(totalEmployees > 0
                ? Math.min(100.0, (compliantEmployees * 100.0) / totalEmployees)
                : 0.0);
        this.avgPerformanceScore   = round(avgPerformanceScore);
        this.intervalMinutes       = intervalMinutes;
    }

    // ---- static helper ----

    /** Round to 2 decimal places — prevents scientific notation in JSON. */
    public static double round(double raw) {
        return Math.round(raw * 100.0) / 100.0;
    }

    // ---- getters / setters ----

    public String getDesignation() { return designation; }
    public void setDesignation(String v) { this.designation = v; }

    public int getTotalEmployees() { return totalEmployees; }
    public void setTotalEmployees(int v) { this.totalEmployees = v; }

    public int getCompliantEmployees() { return compliantEmployees; }
    public void setCompliantEmployees(int v) { this.compliantEmployees = v; }

    public int getNonCompliantEmployees() { return nonCompliantEmployees; }
    public void setNonCompliantEmployees(int v) { this.nonCompliantEmployees = v; }

    /** Always rounded to 2 dp — no scientific notation. */
    @JsonProperty("compliancePercent")
    public double getCompliancePercent() { return round(compliancePercent); }
    public void setCompliancePercent(double v) { this.compliancePercent = round(v); }

    /** Always rounded to 2 dp — no scientific notation. */
    @JsonProperty("avgPerformanceScore")
    public double getAvgPerformanceScore() { return round(avgPerformanceScore); }
    public void setAvgPerformanceScore(double v) { this.avgPerformanceScore = round(v); }

    public long getIntervalMinutes() { return intervalMinutes; }
    public void setIntervalMinutes(long v) { this.intervalMinutes = v; }
}