package com.tamsen.rfidreport.dto;


import lombok.Data;

@Data
public class LoginRequest {
    private String username;
    private String password;
    private String clientCode; // ✅ add this
    private Integer selectedRoleId;
    private Integer roleId;


}
