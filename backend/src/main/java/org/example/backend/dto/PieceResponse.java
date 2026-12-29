
package org.example.backend.dto;

import java.util.List;
import java.util.UUID;

public record PieceResponse(
        UUID id,
        String ref,
        String nom,
        String marque,
        String modele,
        String description,
        List<PieceImageResponse> images,
        Integer anneeDebut,
        Integer anneeFin,
        String generation,
        Double confiance,
        String decision,
        String status,
        UUID analysisId
) {}
