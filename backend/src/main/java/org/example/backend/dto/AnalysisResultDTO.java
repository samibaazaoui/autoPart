package org.example.backend.dto;

import java.util.List;

public record AnalysisResultDTO(
        String provider,
        boolean success,

        String reference,
        String name,
        String brand,
        String model,
        String description,
        Double confidence,

        PartIdentificationDTO visualAnalysis,
        LensResultDTO selectedLensResult,
        Double matchScore,
        String selectionMethod,

        List<ProviderResultDTO> providers,
        List<String> warnings,
        List<LensCandidateDTO> candidates,
        String decision,
        boolean fallbackUsed,
        String fallbackReason
) {}