package com.tamsen.rfidreport.dto;

import lombok.*;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Setter
@Getter


public class AttendanceTrendDto {
    public String date;
    public int newStaff;
    public int oldStaff;
    public int totalStaff;
}
