package com.tamsen.rfidreport.dto;
/**
 * One row of the Designation Room Punch Report.
 *
 * Each row = one employee + one room + one date range.
 * A single doctor will have multiple rows (one per room visited).
 *
 * Fields kept are only what a manager needs to read the report:
 *   - Who visited, which room, how many times, when
 *   - How many visits were expected (based on designation rule)
 *   - How many visits are missing (if any)
 *   - A plain-English visit status
 *
 * Removed: deviation, underPunched, overPunched, extraPunch
 *   — these were internal calculation flags that added no value
 *     to the printed/displayed report. missingPunch and visitStatus
 *     already communicate the same information clearly.
 */
public class DesignationRoomSummary {

    /** Row number (sequential across the full result set). */
    private Integer sNo;

    /** Designation of this employee — e.g. "Duty Medical Officer". */
    private String designation;

    /** Employee ID — e.g. "AE0793". */
    private String employeeId;

    /** Full name — e.g. "Dr. Karthik Raman". */
    private String employeeName;

    /** Room the employee punched into — e.g. "A0502". */
    private String roomNumber;

    /** Tower — e.g. "A". */
    private String tower;

    /** Location / site — e.g. "Pallavaram". */
    private String location;

    /**
     * Total number of RFID punches recorded for this employee
     * in this room during the selected date range.
     * One doctor visiting the same room multiple times in a day
     * will show a count > 1 here.
     */
    private long punchCount;

    /** Time of the first punch in this room (HH:mm:ss). */
    private String firstPunch;

    /** Time of the last punch in this room (HH:mm:ss). */
    private String lastPunch;

    /**
     * Expected punch interval in minutes for this designation,
     * sourced from the designation_interval_rules table
     * (or the static swipeFrequency map as fallback).
     * e.g. 480 min = every 8 hours = 3 visits expected per day.
     */
    private long intervalMinutes;

    /**
     * How many punches were expected in this room over the date range,
     * calculated as: date-range-span-minutes / intervalMinutes.
     * e.g. 1 day (1440 min) / 480 min interval = 3 expected visits.
     */
    private long expectedPunch;

    /**
     * How many expected visits are missing.
     * = max(expectedPunch - punchCount, 0).
     * 0 means they met or exceeded the expected count.
     * Any positive number means they fell short by that many visits.
     */
    private long missingPunch;

    /**
     * Plain-English visit status for display in the report table and PDF.
     * Three possible values:
     *   "Met"                     — visited the expected number of times (or more)
     *   "Short by N visit(s)"     — visited fewer times than expected; N = missingPunch
     *   "Not Visited"             — punchCount is 0 (no record of entry at all)
     *
     * Computed from punchCount, expectedPunch, missingPunch — never stored separately.
     */
    public String getVisitStatus() {
        if (punchCount == 0) return "Not Visited";
        if (missingPunch > 0) return "Short by " + missingPunch + " visit(s)";
        return "Met";
    }

    // getters and setters

    public Integer getsNo() { return sNo; }
    public void setsNo(Integer sNo) { this.sNo = sNo; }

    public String getDesignation() { return designation; }
    public void setDesignation(String designation) { this.designation = designation; }

    public String getEmployeeId() { return employeeId; }
    public void setEmployeeId(String employeeId) { this.employeeId = employeeId; }

    public String getEmployeeName() { return employeeName; }
    public void setEmployeeName(String employeeName) { this.employeeName = employeeName; }

    public String getRoomNumber() { return roomNumber; }
    public void setRoomNumber(String roomNumber) { this.roomNumber = roomNumber; }

    public String getTower() { return tower; }
    public void setTower(String tower) { this.tower = tower; }

    public String getLocation() { return location; }
    public void setLocation(String location) { this.location = location; }

    public long getPunchCount() { return punchCount; }
    public void setPunchCount(long punchCount) { this.punchCount = punchCount; }

    public String getFirstPunch() { return firstPunch; }
    public void setFirstPunch(String firstPunch) { this.firstPunch = firstPunch; }

    public String getLastPunch() { return lastPunch; }
    public void setLastPunch(String lastPunch) { this.lastPunch = lastPunch; }

    public long getIntervalMinutes() { return intervalMinutes; }
    public void setIntervalMinutes(long intervalMinutes) { this.intervalMinutes = intervalMinutes; }

    public long getExpectedPunch() { return expectedPunch; }
    public void setExpectedPunch(long expectedPunch) { this.expectedPunch = expectedPunch; }

    public long getMissingPunch() { return missingPunch; }
    public void setMissingPunch(long missingPunch) { this.missingPunch = missingPunch; }
}