package com.tamsen.rfidreport.dto;

import lombok.Builder;
import lombok.Getter;

import java.util.List;

@Getter
@Builder
public class LocationTowerUpsertDto {

    private String clientCode;
    private String location;
    private String tower;   // optional — null when upserting a location only


    private final List<String> towers;        // always starts with "All"
    private final String       selectedLocation; // echo back for frontend convenience

    private final List<String> locations;     // always starts with "All"
}
