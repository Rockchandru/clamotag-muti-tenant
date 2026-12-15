package com.tamsen.rfidreport.dto;

/**
 * Result row of a GROUP BY range query against report_daily_summary.
 * One row per employee — SUMmed across every day in the requested range.
 * Populated by JPQL "new com.tamsen.rfidreport.dto.RollupAggregateRow(...)"
 * inside ReportDailySummaryRepository — the constructor param order below
 * MUST exactly match the SELECT column order in that query.
 */
public class RollupAggregateRow {

    private String employeeId;
    private String clientCode;
    private String employeeName;
    private String designation;
    private Long towerA, towerB, towerC, towerD, towerE;
    private Long totalPunch, expectedPunch, missingPunch, rawCount;

    public RollupAggregateRow(String clientCode, String employeeId, String employeeName, String designation,
                              Long towerA, Long towerB, Long towerC, Long towerD, Long towerE,
                              Long totalPunch, Long expectedPunch, Long missingPunch, Long rawCount) {
        this.clientCode = clientCode;
        this.employeeId = employeeId;
        this.employeeName = employeeName;
        this.designation = designation;
        this.towerA = towerA == null ? 0L : towerA;
        this.towerB = towerB == null ? 0L : towerB;
        this.towerC = towerC == null ? 0L : towerC;
        this.towerD = towerD == null ? 0L : towerD;
        this.towerE = towerE == null ? 0L : towerE;
        this.totalPunch = totalPunch == null ? 0L : totalPunch;
        this.expectedPunch = expectedPunch == null ? 0L : expectedPunch;
        this.missingPunch = missingPunch == null ? 0L : missingPunch;
        this.rawCount = rawCount == null ? 0L : rawCount;
    }

    public String getEmployeeId() { return employeeId; }
    public String getClientCode() { return clientCode; }
    public String getEmployeeName() { return employeeName; }
    public String getDesignation() { return designation; }
    public Long getTowerA() { return towerA; }
    public Long getTowerB() { return towerB; }
    public Long getTowerC() { return towerC; }
    public Long getTowerD() { return towerD; }
    public Long getTowerE() { return towerE; }
    public Long getTotalPunch() { return totalPunch; }
    public Long getExpectedPunch() { return expectedPunch; }
    public Long getMissingPunch() { return missingPunch; }
    public Long getRawCount() { return rawCount; }
}
