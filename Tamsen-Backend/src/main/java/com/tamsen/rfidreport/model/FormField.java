package com.tamsen.rfidreport.model;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.tamsen.rfidreport.enums.FormFieldType;
import jakarta.persistence.*;
import lombok.*;

/**
 * A single dynamic field within a registration form.
 * Dropdown/Radio/Checkbox fields store their options as a JSON array string.
 */
@Entity
@Table(name = "form_fields")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FormField {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @JsonIgnore


    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "registration_form_id", nullable = false)
    private RegistrationForm registrationForm;

    @Column(name = "field_label", nullable = false, length = 255)
    private String fieldLabel;

    /**
     * Internal key used when storing submitted form values, e.g. "employeeId"
     */
    @Column(name = "field_key", nullable = false, length = 100)
    private String fieldKey;

    @Enumerated(EnumType.STRING)
    @Column(name = "field_type", nullable = false, length = 30)
    private FormFieldType fieldType;

    /**
     * JSON array of option strings for DROPDOWN / RADIO_BUTTON / CHECKBOX.
     * Example: ["Option A","Option B","Option C"]
     */
    @Column(name = "options_json", columnDefinition = "TEXT")
    private String optionsJson;

    @Column(name = "is_required", nullable = false)
    @Builder.Default
    private Boolean isRequired = false;

    @Column(name = "placeholder", length = 255)
    private String placeholder;

    @Column(name = "display_order", nullable = false)
    @Builder.Default
    private Integer displayOrder = 0;
}
