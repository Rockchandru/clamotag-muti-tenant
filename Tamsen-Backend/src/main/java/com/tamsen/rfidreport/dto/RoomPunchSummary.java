package com.tamsen.rfidreport.dto;

import java.time.LocalDateTime;

public class RoomPunchSummary {
    private int sNo;
    private String date;                 // formatted dd/MM/yyyy
    private String employeeNo;
    private String name;
    private String designation;
    private String roomNo;

    private LocalDateTime reportUpdatedAt;
    private LocalDateTime firstPunchDevice;
    private LocalDateTime lastPunchDevice;

    private double totalHours;           // displayed as H.MM where MM = minutes (e.g., 7.34)
    private long actualPunch;            // number of valid in/out pairs
    private Long totalMinutes; // canonical minutes
   // private long allPunch;               // raw swipe rows count
    private long expectedPunch;          // computed from shiftHours and intervalMinutes
    private long intervalMinutes;
    private String location;
    private String clientCode;

    public RoomPunchSummary() {}

    // getters / setters
    public int getsNo() { return sNo; }
    public void setsNo(int sNo) { this.sNo = sNo; }

    public String getDate() { return date; }
    public void setDate(String date) { this.date = date; }

    public String getEmployeeNo() { return employeeNo; }
    public void setEmployeeNo(String employeeNo) { this.employeeNo = employeeNo; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getDesignation() { return designation; }
    public void setDesignation(String designation) { this.designation = designation; }

    public String getRoomNo() { return roomNo; }
    public void setRoomNo(String roomNo) { this.roomNo = roomNo; }

    public LocalDateTime getReportUpdatedAt() { return reportUpdatedAt; }
    public void setReportUpdatedAt(LocalDateTime reportUpdatedAt) { this.reportUpdatedAt = reportUpdatedAt; }

    public LocalDateTime getFirstPunchDevice() { return firstPunchDevice; }
    public void setFirstPunchDevice(LocalDateTime firstPunchDevice) { this.firstPunchDevice = firstPunchDevice; }

    public LocalDateTime getLastPunchDevice() { return lastPunchDevice; }
    public void setLastPunchDevice(LocalDateTime lastPunchDevice) { this.lastPunchDevice = lastPunchDevice; }

    public double getTotalHours() { return totalHours; }
    public void setTotalHours(double totalHours) { this.totalHours = totalHours; }

    public Long getTotalMinutes() { return totalMinutes; }
    public void setTotalMinutes(Long totalMinutes) { this.totalMinutes = totalMinutes;
        // keep legacy totalHours in sync for backward compatibility
        long mins = totalMinutes == null ? 0L : totalMinutes;
        long h = mins / 60;
        long m = mins % 60;
        this.totalHours = h + (m / 100.0);
    }


    public long getActualPunch() { return actualPunch; }
    public void setActualPunch(long actualPunch) { this.actualPunch = actualPunch; }

  //  public long getAllPunch() { return allPunch; }
  //  public void setAllPunch(long allPunch) { this.allPunch = allPunch; }

    public long getExpectedPunch() { return expectedPunch; }
    public void setExpectedPunch(long expectedPunch) { this.expectedPunch = expectedPunch; }

    public long getIntervalMinutes() { return intervalMinutes; }
    public void setIntervalMinutes(long intervalMinutes) { this.intervalMinutes = intervalMinutes; }

    public String getLocation() { return location; }
    public void setLocation(String location) { this.location = location; }
    public String getClientCode() { return clientCode; }
    public void setClientCode(String clientCode) { this.clientCode = clientCode; }
}
