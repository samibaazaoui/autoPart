package org.example.backend.dto;

import java.util.List;

public record ProviderResultDTO(
        String provider,
        boolean success,

        String reference,
        String name,
        String brand,
        String model,
        String description,
        Double confidence,

        String error,

        List<LensResultDTO> lensResults,

        PartIdentificationDTO visualAnalysis,
        LensResultDTO selectedLensResult,
        Integer selectedLensIndex,
        Boolean lensMatchFound,
        Double matchScore,
        String selectionMethod,
        List<LensCandidateDTO> candidates,
        String decision
) {}