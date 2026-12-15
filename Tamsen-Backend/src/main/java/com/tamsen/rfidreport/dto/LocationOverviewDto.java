package com.tamsen.rfidreport.dto;

import lombok.*;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Getter
@Setter

public class LocationOverviewDto {

    private String location;
    private String status;
    private String connection;
    private Long activeDevices;
    private Long checkIns;
    private Long checkOuts;
    private Long lateEntries;
    private Long presentStaff;
    private Long absentStaff;
    private Long onLeave;
}
