package com.tamsen.rfidreport.dto;



import lombok.*;

import java.time.LocalDate;

@Getter
@Setter
@Data
@AllArgsConstructor
@NoArgsConstructor
public class LocationDetailDto {
    public Integer sNo;
    public String location;
    public LocalDate date;
}