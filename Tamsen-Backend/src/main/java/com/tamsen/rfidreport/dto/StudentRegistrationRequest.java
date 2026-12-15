package com.tamsen.rfidreport.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.*;

import java.util.Map;

/**
 * Dynamic registration submission.
 * formData holds key-value pairs matching the session's form fields.
 * The email field is always required at the backend level regardless of form config.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StudentRegistrationRequest {

    @NotNull(message = "Session ID is required")
    private Long sessionId;

    @NotBlank(message = "Full name is required")
    private String fullName;

    @NotBlank(message = "Email is required")
    @Email(message = "Please enter a valid email address.")
    private String email;

    private String mobileNumber;

    /**
     * Optional employee ID extracted from form data for uniqueness check.
     */
    private String employeeId;

    /**
     * All dynamic form fields submitted by the student.
     * e.g. { "department": "IT", "experienceYears": "3", "employeeId": "E001" }
     */
    @NotNull(message = "Form data is required")
    private Map<String, String> formData;
}
