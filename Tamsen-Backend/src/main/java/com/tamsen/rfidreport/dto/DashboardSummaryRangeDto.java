package com.tamsen.rfidreport.dto;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

    /**
     * DashboardSummaryRangeDto
     *
     * ONE response shape for BOTH the default "today" view and a custom
     * date-range pick. The frontend calls the same endpoint either way —
     * see DashboardFastController.
     */
    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    public class DashboardSummaryRangeDto {

        private String clientCode;
        private LocalDate rangeStart;
        private LocalDate rangeEnd;
        private LocalDateTime dataAsOf;

        // true if any day in the requested range had to be computed live
        // during this request (e.g. very first time that date was ever
        // requested). Normally false — everything came from pre-built rows.
        private boolean selfHealed;

        private Long totalDeployedLocations;
        private Long totalActiveDevices;
        private Long totalPunches;
        private Long overallActiveStaff;

        private Integer staffIn;
        private Integer staffOut;
        private Integer lateStaff;

        private Integer presentStaff;
        private Integer absentStaff;
        private Integer onLeaveStaff;

        private Long deviceOnline;
        private Long deviceOffline;
        private Long deviceMaintenance;

        private List<LocationOverviewDto> locationOverview;

}
