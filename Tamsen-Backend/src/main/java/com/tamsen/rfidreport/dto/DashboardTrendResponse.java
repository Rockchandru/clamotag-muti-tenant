package com.tamsen.rfidreport.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor


public class DashboardTrendResponse {

    private List<Integer> hourlyTrend;        // 24 hours data
    private List<ComplianceDto> complianceTrend; // last 7 days %
}
