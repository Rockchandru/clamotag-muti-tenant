package com.tamsen.rfidreport.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Used for view and remove endpoints.
 * Supply at least one of: employeeNumber, cardNumber, or name.
 */
@Data
@NoArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class StaffLookupRequest {
    private String employeeNumber;
    private String cardNumber;
    private String name;
}