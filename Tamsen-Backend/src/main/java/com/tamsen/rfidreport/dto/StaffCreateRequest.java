package com.tamsen.rfidreport.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Request body for creating a new staff record.
 * Only fields that exist in the NameMapping table are included.
 *
 * status accepted values: "ACTIVE" | "INACTIVE"
 *   → ACTIVE   stores "" in DB
 *   → INACTIVE stores "Relived" in DB
 */
@Data
@NoArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class StaffCreateRequest {

    /* required */
    private String employeeNumber;   // employee_number  (REQUIRED, unique)
    private String cardNumber;       // card_number       (REQUIRED, unique)
    private String name;             // name              (REQUIRED)

    /* optional */
    private String clientCode;       // client_code
    private String designation;      // designation
    private String location;         // Location
    private String state;            // State
    private String country;          // Country
    private String status;           // → Status_of_the_emp: "" or "Relived"
}