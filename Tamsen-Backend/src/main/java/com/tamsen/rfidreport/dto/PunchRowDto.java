package com.tamsen.rfidreport.dto;
public class PunchRowDto {
    private int sNo;
    private String employeeId;
    private String name;
    private String designation;
    private int a;
    private int b;
    private int c;
    private int d;
    private int e;
    private int expectedPunch;
    private int actualTotalPunch;
    private int missingPunch;
    private long rawCount;

    public PunchRowDto() {}

    public PunchRowDto(int sNo, String employeeId, String name, String designation,
                       int a, int b, int c, int d, int e,
                       int expectedPunch, int actualTotalPunch, int missingPunch, long rawCount) {
        this.sNo = sNo;
        this.employeeId = employeeId;
        this.name = name;
        this.designation = designation;
        this.a = a;
        this.b = b;
        this.c = c;
        this.d = d;
        this.e = e;
        this.expectedPunch = expectedPunch;
        this.actualTotalPunch = actualTotalPunch;
        this.missingPunch = missingPunch;
        this.rawCount = rawCount;
    }

    public int getsNo() { return sNo; }
    public void setsNo(int sNo) { this.sNo = sNo; }

    public String getEmployeeId() { return employeeId; }
    public void setEmployeeId(String employeeId) { this.employeeId = employeeId; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getDesignation() { return designation; }
    public void setDesignation(String designation) { this.designation = designation; }

    public int getA() { return a; }
    public void setA(int a) { this.a = a; }

    public int getB() { return b; }
    public void setB(int b) { this.b = b; }

    public int getC() { return c; }
    public void setC(int c) { this.c = c; }

    public int getD() { return d; }
    public void setD(int d) { this.d = d; }

    public int getE() { return e; }
    public void setE(int e) { this.e = e; }

    public int getExpectedPunch() { return expectedPunch; }
    public void setExpectedPunch(int expectedPunch) { this.expectedPunch = expectedPunch; }

    public int getActualTotalPunch() { return actualTotalPunch; }
    public void setActualTotalPunch(int actualTotalPunch) { this.actualTotalPunch = actualTotalPunch; }

    public int getMissingPunch() { return missingPunch; }
    public void setMissingPunch(int missingPunch) { this.missingPunch = missingPunch; }

    public long getRawCount() { return rawCount; }
    public void setRawCount(long rawCount) { this.rawCount = rawCount; }
}
