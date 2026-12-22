package org.example.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record PieceValidationRequest(

        @NotBlank
        @Size(max = 100)
        String ref,

        @NotBlank
        @Size(max = 150)
        String nom,

        @NotBlank
        @Size(max = 100)
        String marque,

        @NotBlank
        @Size(max = 100)
        String modele,

        @Size(max = 2000)
        String description

) {}