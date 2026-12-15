package com.tamsen.rfidreport.dto;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.TreeSet;

public class RfidConsolidatedRow {
    private int sNo;
    private String facility;
    private String employeeNo;
    private String name;
    private String dept;
    private String roomNo = "-";
    private long expectedPunch;
    private long totalPunch;

    /** ஒரு வரிக்கு perLine room, அடுத்த வரியில் அடுத்த perLine ... எல்லா room-உம் ஒரே cell-ல். */
    public static String formatRooms(Collection<String> rooms, int perLine) {
        if (rooms == null || rooms.isEmpty()) return "-";
        List<String> list = new ArrayList<>(new TreeSet<>(rooms));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            sb.append(list.get(i));
            if (i < list.size() - 1) {
                sb.append((i + 1) % perLine == 0 ? ",\n" : ", ");
            }
        }
        return sb.toString();
    }

    public int getsNo() { return sNo; }
    public void setsNo(int sNo) { this.sNo = sNo; }
    public String getFacility() { return facility; }
    public void setFacility(String facility) { this.facility = facility; }
    public String getEmployeeNo() { return employeeNo; }
    public void setEmployeeNo(String employeeNo) { this.employeeNo = employeeNo; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getDept() { return dept; }
    public void setDept(String dept) { this.dept = dept; }
    public String getRoomNo() { return roomNo; }
    public void setRoomNo(String roomNo) { this.roomNo = roomNo; }
    public long getExpectedPunch() { return expectedPunch; }
    public void setExpectedPunch(long expectedPunch) { this.expectedPunch = expectedPunch; }
    public long getTotalPunch() { return totalPunch; }
    public void setTotalPunch(long totalPunch) { this.totalPunch = totalPunch; }
}