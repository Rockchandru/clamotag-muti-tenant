package com.tamsen.rfidreport.dto;

import lombok.*;

@AllArgsConstructor
@Data
@Getter
@Setter
@NoArgsConstructor

public class StaffListDto {
    public String id;
    public String name;
    public String designation;
    public String location;
    public String status;
    public String joinDate;
}

