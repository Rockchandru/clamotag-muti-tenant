package com.tamsen.rfidreport.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Response object returned by all staff APIs.
 * Mirrors the NameMapping table columns exactly.
 *
 * statusLabel is a derived, human-readable field:
 *   statusOfTheEmp = ""        → statusLabel = "Active"
 *   statusOfTheEmp = "Relived" → statusLabel = "Relieved"
 */
@Data
@NoArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class StaffResponse {

    private Integer       sno;
    private LocalDateTime dateOfAdding;
    private String        cardNumber;
    private String        employeeNumber;
    private String        name;
    private String        clientCode;
    private String        designation;
    private String        location;
    private String        state;
    private String        country;
    private String        statusOfTheEmp;   // raw DB value: "" or "Relived"
    private String        statusLabel;      // human-readable: "Active" or "Relieved"
}