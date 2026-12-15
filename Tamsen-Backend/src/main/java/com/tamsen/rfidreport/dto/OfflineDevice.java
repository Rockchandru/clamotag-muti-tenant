package com.tamsen.rfidreport.dto;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class OfflineDevice {
    private int sNo;
    private String roomNumber;
    private String location;
    private String floorNumber;

    // Summary fields (optional use)
    private int totalRooms;
    private int reportedRooms;
    private int offlineCount;

    // Row constructor (use this when mapping rows from repo)
    public OfflineDevice(int sNo, String roomNumber, String location, String floorNumber) {
        this.sNo = sNo;
        this.roomNumber = roomNumber;
        this.location = location;
        this.floorNumber = floorNumber;
    }

    // Summary constructor (use this only for summary objects)
    public OfflineDevice(int totalRooms, int reportedRooms, int offlineCount) {
        this.totalRooms = totalRooms;
        this.reportedRooms = reportedRooms;
        this.offlineCount = offlineCount;
    }

    public int getSNo() { return sNo; }

    public String getRoomNumber() { return roomNumber; }
    public String getLocation() { return location; }
    public String getFloorNumber() { return floorNumber; }

    public int getTotalRooms() { return totalRooms; }
    public int getReportedRooms() { return reportedRooms; }
    public int getOfflineCount() { return offlineCount; }

    @Override
    public String toString() {
        return "OfflineDevice{" +
                "sNo=" + sNo +
                ", roomNumber='" + roomNumber + '\'' +
                ", location='" + location + '\'' +
                ", floorNumber='" + floorNumber + '\'' +
                ", totalRooms=" + totalRooms +
                ", reportedRooms=" + reportedRooms +
                ", offlineCount=" + offlineCount +
                '}';
    }
}


