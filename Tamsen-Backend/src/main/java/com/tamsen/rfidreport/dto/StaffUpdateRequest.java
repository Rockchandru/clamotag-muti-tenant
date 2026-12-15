package com.tamsen.rfidreport.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Request body for updating a staff record.
 * employeeNumber is the lookup key (required).
 * All other fields are optional — send only what needs to change.
 */
@Data
@NoArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class StaffUpdateRequest {

    private String employeeNumber;   // REQUIRED – lookup key (cannot be changed)
    private String cardNumber;       // card_number
    private String name;             // name
    private String clientCode;       // client_code
    private String designation;      // designation
    private String location;         // Location
    private String state;            // State
    private String country;          // Country
    private String statusOfTheEmp;           // ACTIVE | INACTIVE
}