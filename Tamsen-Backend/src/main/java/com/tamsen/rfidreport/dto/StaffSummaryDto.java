package com.tamsen.rfidreport.dto;

import lombok.*;

import java.time.LocalDate;

@Setter
@Getter
@Data
@NoArgsConstructor
@AllArgsConstructor

public class StaffSummaryDto {
    public long staffIn;
    public long staffOut;
    public long lateStaff;
    public  LocalDate   date;


    // Popover fields
    public long present;
    public long absent;
    public long onLeave;
}
