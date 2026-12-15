package com.tamsen.rfidreport.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Maps exactly to the existing NameMapping table.
 *
 * Columns:  SNo | date_of_adding | card_number | employee_number |
 *           name | client_code | designation | Location | State | Country | Status_of_the_emp
 *
 * Status convention:   //NameMapping
 *   Active   →  Status_of_the_emp = ""        (empty string)
 *   Inactive →  Status_of_the_emp = "Relived"
 */  // local table = name used like this =namemapping
    // should change before the like live table name exactly =NameMapping


@Entity
@Table(name = "`NameMapping`")
@Data
@NoArgsConstructor
public class NameMapping {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "SNo")
  private Integer sno;

  @Column(name = "date_of_adding")
  private LocalDateTime dateOfAdding;

  @Column(name = "card_number", nullable = false, length = 50)
  private String cardNumber;

  @Column(name = "employee_number", nullable = false, length = 50)
  private String employeeNumber;

  @Column(name = "name", nullable = false, length = 200)
  private String name;

  @Column(name = "client_code", length = 20)
  private String clientCode;

  @Column(name = "designation", length = 50)
  private String designation;

  @Column(name = "Location", length = 100)
  private String location;

  @Column(name = "State", length = 100)
  private String state;

  @Column(name = "Country", length = 100)
  private String country;

  @Column(name = "Status_of_the_emp", length = 20)
  private String statusOfTheEmp = "";

  @PrePersist
  public void onCreate() {
    this.dateOfAdding = LocalDateTime.now();
    if (this.statusOfTheEmp == null) {
      this.statusOfTheEmp = "";
    }
  }
}
/*
@Entity
@Table(name = "NameMapping",
//@Table(name = "NameMapping",
//@Table(name = "\"NameMapping\"",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_namemap_card",   columnNames = {"card_number"}),
                @UniqueConstraint(name = "uk_namemap_empnum", columnNames = {"employee_number"})
        })
@Data
@NoArgsConstructor
public class NameMapping {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "SNo")
  private Integer sno;

  */
/*@Column(name = "date_of_adding", updatable = false)
  private LocalDateTime dateOfAdding;*//*


  @Column(name = "date_of_adding")
  private LocalDateTime dateOfAdding;



  @Column(name = "card_number", nullable = false, length = 50)
  private String cardNumber;

  @Column(name = "employee_number", nullable = false, length = 50)
  private String employeeNumber;

  @Column(name = "name", nullable = false, length = 200)
  private String name;

  @Column(name = "client_code", length = 20)
  private String clientCode;

  @Column(name = "designation", length = 50)
  private String designation;

  @Column(name = "Location", length = 100)
  private String location;

  @Column(name = "State", length = 100)
  private String state;

  @Column(name = "Country", length = 100)
  private String country;

  */
/**
   * "" (empty)   = Active
   * "Relived"    = Inactive / Relieved
   *//*

  @Column(name = "Status_of_the_emp", length = 20)
  private String statusOfTheEmp = "";

  @PrePersist
  public void onCreate() {
   // this.dateOfAdding = LocalDateTime.now();
    if (this.statusOfTheEmp == null) this.statusOfTheEmp = "";
  }
}
*/























/*
package com.tamsen.rfidreport.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Data;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;


@Setter
@Getter
@Entity
@Table(name = "namemapping",
       uniqueConstraints = {
         @UniqueConstraint(name = "uk_namemap_card", columnNames = {"card_number"}),
         @UniqueConstraint(name = "uk_namemap_empnum", columnNames = {"employee_number"})
       })

@Data
@NoArgsConstructor
public class NameMapping {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "sno")
  private Integer sno;

  @Column(name = "date_of_adding")
  private LocalDateTime dateOfAdding;

  @Column(name = "card_number", nullable = false, length = 50)
  private String cardNumber;

  @Column(name = "employee_number", nullable = false, length = 50)
  private String employeeNumber;

  @Column(name = "name", nullable = false, length = 200)
  private String name;

  @Column(name = "client_code", length = 20)
  private String clientCode;

  @Column(name = "designation", length = 50)
  private String designation;

  @Column(name = "location", length = 100)
  private String location;

  @Column(name = "state", length = 100)
  private String state;

  @Column(name = "country", length = 100)
  private String country;

  @Column(name = "status_of_the_emp", length = 20)
  private String statusOfTheEmp;

  @PrePersist
  public void onCreate() {
    this.dateOfAdding = LocalDateTime.now();
  }





}











*/
