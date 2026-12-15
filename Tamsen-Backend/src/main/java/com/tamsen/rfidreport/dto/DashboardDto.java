package com.tamsen.rfidreport.dto;

public class DashboardDto {
    private Long totalDeployedLocations;
    private Long totalActiveDevices;
    private Long totalPunches;
    private Long overallActiveStaff;

    public DashboardDto() {}

    public DashboardDto(Long totalDeployedLocations, Long totalActiveDevices, Long totalPunches, Long overallActiveStaff) {
        this.totalDeployedLocations = totalDeployedLocations;
        this.totalActiveDevices = totalActiveDevices;
        this.totalPunches = totalPunches;
        this.overallActiveStaff = overallActiveStaff;
    }

    public Long getTotalDeployedLocations() { return totalDeployedLocations; }
    public void setTotalDeployedLocations(Long totalDeployedLocations) { this.totalDeployedLocations = totalDeployedLocations; }

    public Long getTotalActiveDevices() { return totalActiveDevices; }
    public void setTotalActiveDevices(Long totalActiveDevices) { this.totalActiveDevices = totalActiveDevices; }

    public Long getTotalPunches() { return totalPunches; }
    public void setTotalPunches(Long totalPunches) { this.totalPunches = totalPunches; }

    public Long getOverallActiveStaff() { return overallActiveStaff; }
    public void setOverallActiveStaff(Long overallActiveStaff) { this.overallActiveStaff = overallActiveStaff; }
}