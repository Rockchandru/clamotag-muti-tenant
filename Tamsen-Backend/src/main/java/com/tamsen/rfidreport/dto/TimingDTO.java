package com.tamsen.rfidreport.dto;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter

public class TimingDTO {

    private String interval;
    private String time;
    private String employeeId;
    private String tower;
    private Integer count;

    public TimingDTO() {
    }

    public TimingDTO(String interval, String time, String employeeId, String tower, Integer count) {
        this.interval = interval;
        this.time = time;
        this.employeeId = employeeId;
        this.tower = tower;
        this.count = count;
    }

    public String getInterval() {
        return interval;
    }

    public void setInterval(String interval) {
        this.interval = interval;
    }

    public String getTime() {
        return time;
    }

    public void setTime(String time) {
        this.time = time;
    }

    public String getEmployeeId() {
        return employeeId;
    }

    public void setEmployeeId(String employeeId) {
        this.employeeId = employeeId;
    }

    public String getTower() {
        return tower;
    }

    public void setTower(String tower) {
        this.tower = tower;
    }

    public Integer getCount() {
        return count;
    }

    public void setCount(Integer count) {
        this.count = count;
    }
}
