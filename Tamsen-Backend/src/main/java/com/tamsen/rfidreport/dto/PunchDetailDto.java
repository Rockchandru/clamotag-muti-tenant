package com.tamsen.rfidreport.dto;


import lombok.*;

@Getter
@Setter
@Data
@AllArgsConstructor
@NoArgsConstructor

public class PunchDetailDto {
    public Integer sNo;
    public String location;
    public Long totalPunch;
}