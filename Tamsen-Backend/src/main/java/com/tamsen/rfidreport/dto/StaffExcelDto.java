package com.tamsen.rfidreport.dto;
import java.time.LocalDateTime;

import lombok.Data;
import lombok.Getter;
import lombok.Setter;

@Data
@Getter
@Setter
public class StaffExcelDto {
    private LocalDateTime dateOfAdding;
    private String cardNumber;

    private String employeeNumber;

    private String name;

    private String clientCode;

    private String designation;

    private String location;

    private String state;

    private String country;
}