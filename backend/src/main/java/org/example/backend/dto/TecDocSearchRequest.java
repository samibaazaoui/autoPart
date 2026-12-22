package org.example.backend.dto;

import lombok.Data;

@Data
public class TecDocSearchRequest {
    private String reference;
    private String name;
    private String brand;
    private String model;
    private Integer vehicleYear;
}