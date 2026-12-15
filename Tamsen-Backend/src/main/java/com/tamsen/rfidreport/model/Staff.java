package com.tamsen.rfidreport.model;


import jakarta.persistence.*;
import jakarta.validation.constraints.NotNull;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;


@Entity
@Table(name = "staffs")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Staff {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(length = 10)
    private String employeeId;
    @Column
    private Integer created_by;

    @Column(nullable = false, length = 120)
    private String firstName;

    @Column(nullable = false,length = 120)
    private String lastName;

    @Column( length = 5)
    private String bloodGroup;

    @NotNull(message = "Gender is required")
    private String gender;

    @Column( length = 120)
    private LocalDate dateOfBirth;


    @Column(unique = true, length = 120)
    private String email;

    @Column(unique = true, length = 120)
    private String personalEmail;

    @Column( length = 250)
    private String currentAddress;

    @Column(length = 50)
    private String currentArea;

    @Column(length = 50)
    private String currentState;

    @Column( length = 50)
    private String currentCity;

    @Column( length = 50)
    private String currentPinCode;

    @Column( length = 50)
    private String currentCountry;

    @Column( length = 10)
    private String workStatus;

    @Column(unique = true, length = 50)
    private String mobileNumber;

    @Column( length = 50)
    private String emergencyNumber;

    @Column( length = 120)
    private String guardianName;

    @Column(nullable = false)
    private LocalDateTime createdAt;
    @Column(nullable = false)
    private LocalDateTime updatedAt;

    @Column(name = "client_code", nullable = false)
    private String clientCode;

    @OneToOne(mappedBy = "staff", fetch = FetchType.LAZY)
    private User user;

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
        this.updatedAt = LocalDateTime.now();
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }
}