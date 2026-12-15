package com.tamsen.rfidreport.dto;

import lombok.*;


@Data
@NoArgsConstructor
@Getter
@Setter

public class PunchSummaryDto {
    public long checkIn;
    public long checkOut;
    public long lateEntries;

    public PunchSummaryDto(long checkIn, long checkOut, long lateEntries) {
        this.checkIn = checkIn;
        this.checkOut = checkOut;
        this.lateEntries = lateEntries;
    }
}
