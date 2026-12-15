package com.tamsen.rfidreport.dto;



public class StaffFoodRow {
    private Integer sNo;
    private String date;         // formatted dd/MM/yyyy for display
    private String employeeNo;
    private String name;
    private String location;
    private String designation;
    private String placeType;
    private String breakfast;    // "Y" or "N"
    private String lunch;        // "Y" or "N"
    private String dinner;       // "Y" or "N"
    private String clientCode;

    public StaffFoodRow() {}

    public Integer getsNo() { return sNo; }
    public void setsNo(Integer sNo) { this.sNo = sNo; }
    public String getDate() { return date; }
    public void setDate(String date) { this.date = date; }
    public String getEmployeeNo() { return employeeNo; }
    public void setEmployeeNo(String employeeNo) { this.employeeNo = employeeNo; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getLocation() { return location; }
    public void setLocation(String location) { this.location = location; }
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
    public String getClientCode() { return clientCode; }
    public void setClientCode(String clientCode) { this.clientCode = clientCode; }
}
