package com.tamsen.rfidreport.repository;

public interface RangeSumProjection {

    Long getTotalPunches();
    Integer getStaffIn();
    Integer getStaffOut();
    Integer getLateStaff();
    Long getDayCount();
}
