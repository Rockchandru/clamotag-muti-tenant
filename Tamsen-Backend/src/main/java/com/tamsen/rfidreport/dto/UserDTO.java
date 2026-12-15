package com.tamsen.rfidreport.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Set;


@Data
@AllArgsConstructor
@NoArgsConstructor
public class UserDTO {

    private String username;
    private String password;
    private String fullName;
    private String email;

    private List<String> roles;

    private List<String> permissions;

    // optional UI preference and selected role
    private Integer selectedRoleId;
    private Boolean hideScreen;

}

