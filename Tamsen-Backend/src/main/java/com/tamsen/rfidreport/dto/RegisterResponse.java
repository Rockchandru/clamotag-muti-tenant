package com.tamsen.rfidreport.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class RegisterResponse {
    private Long userId;
    private String username;
    private String message;
    private Integer branch_id;
    private String branch_access;

}
