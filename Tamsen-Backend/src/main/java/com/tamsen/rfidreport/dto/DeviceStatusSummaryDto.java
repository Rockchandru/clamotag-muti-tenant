package com.tamsen.rfidreport.dto;

import lombok.*;

@Setter
@Data
@Getter
@NoArgsConstructor

public class DeviceStatusSummaryDto {

    public long online;
    public long offline;
    public long maintenance;

    public DeviceStatusSummaryDto(long online, long offline, long maintenance) {
        this.online = online;
        this.offline = offline;
        this.maintenance = maintenance;
    }
}
