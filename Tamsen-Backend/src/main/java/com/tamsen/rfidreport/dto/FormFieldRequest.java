package com.tamsen.rfidreport.dto;


import com.tamsen.rfidreport.enums.FormFieldType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.*;

import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FormFieldRequest {

    private Long id; // null for new fields, non-null for edit

    @NotBlank(message = "Field label is required")
    private String fieldLabel;

    @NotBlank(message = "Field key is required")
    private String fieldKey;

    @NotNull(message = "Field type is required")
    private FormFieldType fieldType;

    /**
     * Options list for DROPDOWN / RADIO_BUTTON / CHECKBOX.
     * Will be serialised to JSON for storage.
     */
    private List<String> options;

    @Builder.Default
    private Boolean isRequired = false;

    private String placeholder;

    private Integer displayOrder;
}
