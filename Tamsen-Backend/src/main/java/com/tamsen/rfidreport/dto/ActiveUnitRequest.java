package com.tamsen.rfidreport.dto;

/** JSON contract used by Active Units create/update endpoints. */
public record ActiveUnitRequest(
        String state,
        String city,
        String location,
        String tower,
        Integer noOfDevices,
        String date,
        String clientCode) {
}
