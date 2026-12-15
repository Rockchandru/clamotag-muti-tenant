package com.tamsen.rfidreport.model;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;



@Entity
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@Table(name = "client")
public class Client {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "client_id")
    private String clientId;
    @Column(name = "secret_hash")
    private String secretHash;
    @Column(name = "client_name")
    private String clientName;
    private String scopes;
    private String status;
    @Column(name = "rate_limit")
    private String rateLimit;
}