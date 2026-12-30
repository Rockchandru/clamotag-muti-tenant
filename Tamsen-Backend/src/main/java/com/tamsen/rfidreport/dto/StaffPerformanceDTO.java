package com.tamsen.rfidreport.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * DTO for Top / Low Performing Staff API response.
 *
 * FIX: performanceScore is always rounded to 2 decimal places so
 *      the frontend never receives scientific notation (e.g. 9.68E-4).
 *      Tiny values like 0.000968... become 0.00.
 */
public class StaffPerformanceDTO {

    private int rank;
    private String employeeNo;
    private String clientCode;
    private String name;
    private String designation;
    private String location;
    private int presentDays;
    private int totalDays;
    private long actualPunch;
    private long expectedPunch;
    private double performanceScore;

    // ---- constructors ----

    public StaffPerformanceDTO() {}

    public StaffPerformanceDTO(String employeeNo, String name, String designation,
                               String location, int presentDays, int totalDays,
                               long actualPunch, long expectedPunch) {
        this.employeeNo    = employeeNo;
        this.name          = name;
        this.designation   = designation;
        this.location      = location;
        this.presentDays   = presentDays;
        this.totalDays     = totalDays;
        this.actualPunch   = actualPunch;
        this.expectedPunch = expectedPunch;
        this.performanceScore = roundScore(
                expectedPunch > 0 ? Math.min(100.0, (actualPunch * 100.0) / expectedPunch) : 0.0
        );
    }

    // ---- static helper ----

    /** Round to 2 decimal places — prevents scientific notation in JSON. */
    public static double roundScore(double raw) {
        return Math.round(raw * 100.0) / 100.0;
    }

    // ---- getters / setters ----

    public int getRank() { return rank; }
    public void setRank(int rank) { this.rank = rank; }

    public String getEmployeeNo() { return employeeNo; }
    public void setEmployeeNo(String v) { this.employeeNo = v; }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public String getClientCode() { return clientCode; }
    public void setClientCode(String v) { this.clientCode = v; }

    public String getName() { return name; }
    public void setName(String v) { this.name = v; }

    public String getDesignation() { return designation; }
    public void setDesignation(String v) { this.designation = v; }

    public String getLocation() { return location; }
    public void setLocation(String v) { this.location = v; }

    public int getPresentDays() { return presentDays; }
    public void setPresentDays(int v) { this.presentDays = v; }

    public int getTotalDays() { return totalDays; }
    public void setTotalDays(int v) { this.totalDays = v; }

    public long getActualPunch() { return actualPunch; }
    public void setActualPunch(long v) { this.actualPunch = v; }

    public long getExpectedPunch() { return expectedPunch; }
    public void setExpectedPunch(long v) { this.expectedPunch = v; }

    /**
     * Always returns rounded value. Jackson serialises this — so
     * 0.000968... → 0.0 instead of 9.68E-4.
     */
    @JsonProperty("performanceScore")
    public double getPerformanceScore() { return roundScore(performanceScore); }

    public void setPerformanceScore(double v) { this.performanceScore = roundScore(v); }
}