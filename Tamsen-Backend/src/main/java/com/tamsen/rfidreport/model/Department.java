package com.tamsen.rfidreport.model;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.*;

import java.util.HashSet;
import java.util.Set;

@Entity
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "departments", indexes = {
        @Index(name = "idx_department_name", columnList = "department_name")
})
public class Department {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name="department_name", nullable=false, length=100, unique=true)
    @NotBlank
    @Size(max=100)
    private String departmentName;
    @Column(length=255)
    @Size(max=255)
    private String description;
    //@OneToMany(mappedBy = "department")
    //private Set<RolePermission> rolePermissions = new HashSet<>();

    //@OneToMany(mappedBy = "department")
    //private Set<Role> userRoles = new HashSet<>();

}

