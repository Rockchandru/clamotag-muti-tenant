package com.tamsen.rfidreport.model;

import com.fasterxml.jackson.annotation.JsonManagedReference;
import jakarta.persistence.*;
import lombok.*;

import java.util.HashSet;
import java.util.Set;
@Entity
@Table(name = "modules", indexes = {
    @Index(name = "idx_module_name", columnList = "module_name")
})
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class RfidModule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "module_name", nullable = false, length = 100, unique = true)
    private String moduleName;

    @Column(length = 255)
    private String description;

    @OneToMany(mappedBy = "rfidModule", cascade = CascadeType.ALL, fetch = FetchType.LAZY, orphanRemoval = true)
    @JsonManagedReference
    private Set<Permission> permissions = new HashSet<>();
}
