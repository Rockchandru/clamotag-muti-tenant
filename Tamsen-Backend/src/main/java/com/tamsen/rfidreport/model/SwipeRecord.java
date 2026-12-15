package com.tamsen.rfidreport.model;

import java.time.LocalDateTime;

public class SwipeRecord {
    private LocalDateTime time;
    private String tower;

    public SwipeRecord(LocalDateTime time, String tower) {
        this.time = time;
        this.tower = tower;
    }

    public LocalDateTime getTime() { return time; }
    public String getTower() { return tower; }

    @Override
    public String toString() { return time + " [" + tower + "]"; }
}
