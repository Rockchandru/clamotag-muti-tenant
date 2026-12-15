package com.tamsen.rfidreport.dto;

import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;
import java.time.LocalDate;

/**
 * DTO for Active Units report.
 * Lombok generates getters, setters, equals, hashCode, toString,
 * and constructors automatically.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ActiveUnitReportDTO {
    private Long id; // <-- id used to delete the Active unite table id
    private String tower;
    private String location;
    private int noOfDevices;
    private String status;
    private String clientCode;
    private String state;
    private String city;
    private LocalDate date;
}
