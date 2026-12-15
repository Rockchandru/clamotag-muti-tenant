package com.tamsen.rfidreport.dto;


import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@AllArgsConstructor
@Data
@NoArgsConstructor

public class ComplianceDto {

    private String date;
    private Double value;
}

