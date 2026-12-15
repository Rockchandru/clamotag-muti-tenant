package com.tamsen.rfidreport.dto;

import java.time.LocalDate;
import java.time.LocalTime;

public record MainResponseDTO(
        LocalDate date,
        LocalTime timeFromDevice,
        String roomNumber,
        String cardNumber,
        String location,
        String tower,
        String placeType,
        String floorNumber,
        String name,
        String employeeNo,
        String clientCode,
        String designation
) {}