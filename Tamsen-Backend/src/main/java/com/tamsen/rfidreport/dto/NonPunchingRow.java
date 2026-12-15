package com.tamsen.rfidreport.dto;

public class NonPunchingRow {


        private int sno;
        private String employeeId;
        private String employeeName;
        private String designation;

        // No-args constructor
        public NonPunchingRow() {
        }

        // All-args constructor
        public NonPunchingRow(int sno, String employeeId, String employeeName, String designation) {
            this.sno = sno;
            this.employeeId = employeeId;
            this.employeeName = employeeName;
            this.designation = designation;
        }

        public int getSno() {
            return sno;
        }

        public void setSno(int sno) {
            this.sno = sno;
        }

        public String getEmployeeId() {
            return employeeId;
        }

        public void setEmployeeId(String employeeId) {
            this.employeeId = employeeId;
        }

        public String getEmployeeName() {
            return employeeName;
        }

        public void setEmployeeName(String employeeName) {
            this.employeeName = employeeName;
        }

        public String getDesignation() {
            return designation;
        }

        public void setDesignation(String designation) {
            this.designation = designation;
        }
    }


