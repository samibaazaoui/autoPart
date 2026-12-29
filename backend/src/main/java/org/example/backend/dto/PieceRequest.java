
package org.example.backend.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record PieceRequest(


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
        String description,

        @Min(1900) @Max(2100)

        Integer anneeDebut,

        @Min(1900) @Max(2100)
        Integer anneeFin,

        @Size(max = 50)
        String generation

) {}
