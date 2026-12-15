package com.tamsen.rfidreport.model;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

@Entity
@Table(name = "Main")
public class EmployeeSwipe {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "sno")
    private Integer sNo;

    @Column(name = "date")
    private LocalDate date;

    @Column(name = "time_from_device")
    private LocalTime timeFromDevice;

    @Column(name = "time_of_sheet_update")
    private LocalDateTime timeOfSheetUpdate;

    @Column(name = "room_number")
    private String roomNumber;

    @Column(name = "card_number")
    private String cardNumber;

    @Column(name = "location")
    private String location;

    @Column(name = "tower")
    private String tower;

    @Column(name = "place_type")
    private String placeType;

    @Column(name = "floor_number")
    private String floorNumber;

    @Column(name = "name")
    private String name;

    @Column(name = "employee_no")
    private String employeeNo;

    @Column(name = "client_code")
    private String clientCode;

    @Column(name = "designation")
    private String designation;

    @Column(name = "name_staff_on_duty")
    private String nameStaffOnDuty;

    @Column(name = "on_duty_emp_no")
    private String onDutyEmpNo;

    @Column(name = "shift")
    private String shift;

    @Column(name = "swipe_time")
    private LocalDateTime swipeTime;

    // getters and setters
    public Integer getSNo() { return sNo; }
    public void setSNo(Integer sNo) { this.sNo = sNo; }

    public LocalDate getDate() { return date; }
    public void setDate(LocalDate date) { this.date = date; }

    public LocalTime getTimeFromDevice() { return timeFromDevice; }
    public void setTimeFromDevice(LocalTime timeFromDevice) { this.timeFromDevice = timeFromDevice; }

    public LocalDateTime getTimeOfSheetUpdate() { return timeOfSheetUpdate; }
    public void setTimeOfSheetUpdate(LocalDateTime timeOfSheetUpdate) { this.timeOfSheetUpdate = timeOfSheetUpdate; }

    public String getRoomNumber() { return roomNumber; }
    public void setRoomNumber(String roomNumber) { this.roomNumber = roomNumber; }

    public String getCardNumber() { return cardNumber; }
    public void setCardNumber(String cardNumber) { this.cardNumber = cardNumber; }

    public String getLocation() { return location; }
    public void setLocation(String location) { this.location = location; }

    public String getTower() { return tower; }
    public void setTower(String tower) { this.tower = tower; }

    public String getPlaceType() { return placeType; }
    public void setPlaceType(String placeType) { this.placeType = placeType; }

    public String getFloorNumber() { return floorNumber; }
    public void setFloorNumber(String floorNumber) { this.floorNumber = floorNumber; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getEmployeeNo() { return employeeNo; }
    public void setEmployeeNo(String employeeNo) { this.employeeNo = employeeNo; }

    public String getClientCode() { return clientCode; }
    public void setClientCode(String clientCode) { this.clientCode = clientCode; }

    public String getDesignation() { return designation; }
    public void setDesignation(String designation) { this.designation = designation; }

    public String getNameStaffOnDuty() { return nameStaffOnDuty; }
    public void setNameStaffOnDuty(String nameStaffOnDuty) { this.nameStaffOnDuty = nameStaffOnDuty; }

    public String getOnDutyEmpNo() { return onDutyEmpNo; }
    public void setOnDutyEmpNo(String onDutyEmpNo) { this.onDutyEmpNo = onDutyEmpNo; }

    public String getShift() { return shift; }
    public void setShift(String shift) { this.shift = shift; }

    public LocalDateTime getSwipeTime() { return swipeTime; }
    public void setSwipeTime(LocalDateTime swipeTime) { this.swipeTime = swipeTime; }
}