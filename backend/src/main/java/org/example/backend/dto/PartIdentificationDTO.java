
package org.example.backend.dto;

public record PartIdentificationDTO(
        String reference,
        String name,
        String brand,
        String model,
        String description,
        Double confidence
) {}
