package com.tamsen.rfidreport.dto;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tamsen.rfidreport.model.Registration;
import lombok.*;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * Registration response DTO.
 *
 * FIX (Issue 2): Previously the raw Registration entity was returned.
 * Registration.student had @JsonIgnore so fullName and email were
 * missing in the registration list — showed as "—" in the UI.
 *
 * This DTO flattens student info directly (fullName, email, employeeId)
 * and parses formDataJson into a typed Map so the frontend can access
 * any dynamic form field by its key (e.g. formData.department).
 *
 * Also handles the case where fullName/email comes from formDataJson
 * (when student registered with a form that has different field keys).
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)

public class RegistrationResponse {

    private Long          id;
    private String        registrationCode;
    private LocalDateTime registeredAt;

    // Student info — directly included, no lazy proxy
    private Long   studentId;
    private String fullName;
    private String email;
    private String mobileNumber;
    private String employeeId;

    // Dynamic form data as a parsed Map
    // Frontend accesses: formData.department, formData.floor, etc.
    private Map<String, String> formData;

    // Raw JSON — kept for backward compatibility
    private String formDataJson;

    private static final ObjectMapper MAPPER = new ObjectMapper();

    public static RegistrationResponse from(Registration reg) {
        RegistrationResponse dto = new RegistrationResponse();
        dto.setId(reg.getId());
        dto.setRegistrationCode(reg.getRegistrationCode());
        dto.setRegisteredAt(reg.getRegisteredAt());
        dto.setFormDataJson(reg.getFormDataJson());

        // Flatten student info
        if (reg.getStudent() != null) {
            dto.setStudentId(reg.getStudent().getId());
            dto.setFullName(reg.getStudent().getFullName());
            dto.setEmail(reg.getStudent().getEmail());
            dto.setMobileNumber(reg.getStudent().getMobileNumber());
            dto.setEmployeeId(reg.getStudent().getEmployeeId());
        }

        // Parse formDataJson → Map
        if (reg.getFormDataJson() != null && !reg.getFormDataJson().isBlank()) {
            try {
                Map<String, String> parsed = MAPPER.readValue(
                        reg.getFormDataJson(),
                        new TypeReference<Map<String, String>>() {});
                dto.setFormData(parsed);

                // Fallback: get name/email from form fields if not in student table
                if (dto.getFullName() == null || dto.getFullName().isBlank()) {
                    dto.setFullName(
                            parsed.getOrDefault("fullName",
                                    parsed.getOrDefault("userName",
                                            parsed.getOrDefault("studentName",
                                                    parsed.getOrDefault("name", null)))));
                }
                if (dto.getEmail() == null || dto.getEmail().isBlank()) {
                    dto.setEmail(
                            parsed.getOrDefault("email",
                                    parsed.getOrDefault("emailAddress",
                                            parsed.getOrDefault("mail", null))));
                }
                if (dto.getEmployeeId() == null) {
                    dto.setEmployeeId(parsed.getOrDefault("employeeId",
                            parsed.getOrDefault("empId", null)));
                }
            } catch (JsonProcessingException e) {
                // keep formDataJson raw if parse fails
            }
        }

        return dto;
    }
}
