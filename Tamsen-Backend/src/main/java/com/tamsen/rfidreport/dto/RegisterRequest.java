package com.tamsen.rfidreport.dto;

import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;
import java.util.Set;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class RegisterRequest {
    private String username;
    private String password;
    private Integer branch_id;
    private String branch_access;
    private String fullName;
    private String email;

    // Optional: role and specific permissions
    private Long roleId;
    private Set<Long> selectedpermissionIds;
    private Set<Long> AddpermissionIds;
    private Set<Long> RemovepermissionIds;

    // ===== Staff fields =====
    private String employeeId;
    private String firstName;
    private String lastName;
    private String mobileNumber;
    private String personalEmail;
    private String gender;
    private String bloodGroup;
    private String dateOfBirth;
    private String currentAddress;
    private String currentCountry;
    private String currentState;
    private String currentCity;
    private String currentPincode;
    private String emergencyNumber;
    private String guardianName;
    private String workStatus;
    private String currentArea;
    private String clientCode;

}
