package com.tamsen.rfidreport.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO for Active Units report.
 * Lombok generates getters, setters, equals, hashCode, toString,
 * and constructors automatically.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ClientRegisterResponse {
    private String clientId;
    private String clientSecret;
    private String message;
}