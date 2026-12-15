package com.tamsen.rfidreport.model;

import java.util.Map;

public class EmployeeFloorSummary {

    private Integer sNo;
    private String employeeId;
    private String employeeName;
    private String designation;
    private String client_code;
    // Legacy fixed tower fields
    private Long towerA;
    

	private Long towerB;
    private Long towerC;
    private Long towerD;
    private Long towerE;

    // Dynamic towers
    private Map<String, Long> towerPunches;

    private Long actualTotalPunch;  // valid punches
    private Long missingPunch;
    private Long expectedPunch;
    private Long totalpunch;        // raw punches
    private String location;


    // Minimal constructor
    public EmployeeFloorSummary(
            Integer sNo, String employeeId, String employeeName, String designation,
            Map<String, Long> towerPunches,
            Long total, Long missingPunch
    ) {
        this.sNo = sNo;
        this.employeeId = employeeId;
        this.employeeName = employeeName;
        this.designation = designation;
        this.towerPunches = towerPunches;

        this.towerA = getFromMap(towerPunches, "A");
        this.towerB = getFromMap(towerPunches, "B");
        this.towerC = getFromMap(towerPunches, "C");
        this.towerD = getFromMap(towerPunches, "D");
        this.towerE = getFromMap(towerPunches, "E");

        this.actualTotalPunch = total != null ? total : 0L;
       // this.missingPunch = missingPunch != null ? missingPunch : 0L;
        this.expectedPunch = 0L;
        this.totalpunch = 0L;
    }

    // Extended constructor
    public EmployeeFloorSummary(
            Integer sNo, String employeeId, String employeeName, String designation,
            Map<String, Long> towerPunches,
            Long total, Long missingPunch, Long expectedPunch, Long rawCount
    ) {
        this(sNo, employeeId, employeeName, designation, towerPunches, total, missingPunch);
        this.expectedPunch = expectedPunch != null ? expectedPunch : 0L;
        this.totalpunch = rawCount != null ? rawCount : 0L;
    }

    private Long getFromMap(Map<String, Long> map, String key) {
        if (map == null) return 0L;
        Long v = map.get(key);
        return v != null ? v : 0L;
    }

    // Getters
    public Integer getsNo() { return sNo; }
   // public void setsNo(int sNo) { this.sNo = sNo; }
   // public int getsNo() { return this.sNo; }
// ✅ S.No setter
public void setsNo(int sNo) { this.sNo = sNo; }
    public String getEmployeeId() { return employeeId; }
    public String getEmployeeName() { return employeeName; }
    public String getDesignation() { return designation; }

    public Long getTowerA() { return towerA != null ? towerA : 0L; }
    public Long getTowerB() { return towerB != null ? towerB : 0L; }
    public Long getTowerC() { return towerC != null ? towerC : 0L; }
    public Long getTowerD() { return towerD != null ? towerD : 0L; }
    public Long getTowerE() { return towerE != null ? towerE : 0L; }

    public Map<String, Long> getTowerPunches() { return towerPunches; }

    // ✅ Alias for backward compatibility
    public Long getTotal() { return actualTotalPunch != null ? actualTotalPunch : 0L; }
    public void setTotal(Long total) { this.actualTotalPunch = total; }


    public Long getMissingPunch() {
        long expected = getExpectedPunch();
        long total = getTotal();
        return Math.max(0, expected - total); //  missing punch issues fixed defensive: never negative
    }

    //public Long getMissingPunch() { return missingPunch != null ? missingPunch : 0L; }
    public Long getExpectedPunch() { return expectedPunch != null ? expectedPunch : 0L; }
    public Long getRawCount() { return totalpunch != null ? totalpunch : 0L; }

    public long getShortfall() { return getExpectedPunch() - getTotal(); }

    public String getClient_code() {
		return client_code;
	}

	public void setClient_code(String client_code) {
		this.client_code = client_code;
	}

    public String getLocation() { return location; }
    public void setLocation(String location) { this.location = location; }

    @Override
    public String toString() {
        return String.format(
            "EmployeeFloorSummary [sNo=%d, employeeId=%s, employeeName=%s, designation=%s, Towers=%s, Expected=%d, Total=%d, Missing=%d, Raw=%d]",
            sNo, employeeId, employeeName, designation,
            towerPunches,
            getExpectedPunch(), getTotal(), getMissingPunch(), getRawCount()
        );
    }
}




















