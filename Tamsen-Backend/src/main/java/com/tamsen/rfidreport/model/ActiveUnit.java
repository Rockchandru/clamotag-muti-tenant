package com.tamsen.rfidreport.model;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "Activeunits_table")
public class ActiveUnit {

        @Id
        @GeneratedValue(strategy = GenerationType.IDENTITY)
        private Long id;

        @Column(name = "location")
        private String location;

        @Column(name = "state")
        private String state;

        @Column(name = "tower")
        private String tower;

        @Column(name = "no_of_devices")
        private int noOfDevices;

        @Column(name = "unit_date")
        private LocalDate unitDate;

        @Column(name = "client_code", nullable = true)
        private String clientCode;

        @Column(name = "created_at", nullable = true)
        private LocalDateTime createdAt;

        @PrePersist
        protected void onCreate() {
                if (this.createdAt == null) {
                        this.createdAt = LocalDateTime.now();
                }
        }

        public ActiveUnit() {}

        public ActiveUnit(String location, String tower, int noOfDevices, String clientCode) {
                this.location = location;
                this.tower = tower;
                this.noOfDevices = noOfDevices;
                this.clientCode = clientCode;
                this.createdAt = LocalDateTime.now();
        }

        // Getters and Setters
        public Long getId() { return id; }
        public void setId(Long id) { this.id = id; }

        public String getLocation() { return location; }
        public void setLocation(String location) { this.location = location; }

        public String getState() { return state; }
        public void setState(String state) { this.state = state; }

        public String getTower() { return tower; }
        public void setTower(String tower) { this.tower = tower; }

        public int getNoOfDevices() { return noOfDevices; }
        public void setNoOfDevices(int noOfDevices) { this.noOfDevices = noOfDevices; }

        public LocalDate getUnitDate() { return unitDate; }
        public void setUnitDate(LocalDate unitDate) { this.unitDate = unitDate; }

        public String getClientCode() { return clientCode; }
        public void setClientCode(String clientCode) { this.clientCode = clientCode; }

        public LocalDateTime getCreatedAt() { return createdAt; }
        public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

        @Override
        public String toString() {
                return "ActiveUnit{id=" + id + ", location='" + location + "', tower='" + tower +
                        "', noOfDevices=" + noOfDevices + ", clientCode='" + clientCode + "'}";
        }
}
