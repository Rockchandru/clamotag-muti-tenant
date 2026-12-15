package com.tamsen.rfidreport.dto;

import lombok.Data;
import java.time.LocalDate;

/**
 * UserCreateRequest — updated with companyId for company-scoped user creation.
 */
@Data
public class UserCreateRequest {

    // ── Auth ──────────────────────────────────────────────────────────
    private String username;
    private String password;
    private String email;
    private String fullName;
    private String status;   // "ACTIVE" | "INACTIVE"

    // ── Role ──────────────────────────────────────────────────────────
    private Long roleId;

    // ── Scope — NEW ───────────────────────────────────────────────────
    /** Company this user belongs to. Required for COMPANY_ADMIN, BRANCH_MANAGER, USER. */
    private Long companyId;

    // ── Branch assignment (existing) ──────────────────────────────────
    private Integer branchId;
    private String  branch_access;

    // ── Personal info ─────────────────────────────────────────────────
    private String firstName;
    private String lastName;
    private String gender;
    private LocalDate dob;
    private String bloodGroup;
    private String mobileNumber;
    private String emergencyNumber;
    private String guardianName;
    private String personalEmail;

    // ── Address ───────────────────────────────────────────────────────
    private String addressLine1;
    private String country;
    private String state;
    private String city;
    private String pincode;
}