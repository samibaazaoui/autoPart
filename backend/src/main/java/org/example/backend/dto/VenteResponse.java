package org.example.backend.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

public record VenteResponse(
        UUID id,
        UUID pieceId,
        String nom,
        String marque,
        String modele,
        String ref,
        String imageUrl,
        BigDecimal prix,
        LocalDateTime dateVente
) {}