package org.example.backend.dto;

import java.util.List;

public record LensCandidateDTO(
        int index,
        LensResultDTO lens,

        // Extracted from the Lens title only
        String partName,
        String vehicleBrand,
        String vehicleModel,
        String generation,
        Integer yearStart,
        Integer yearEnd,
        String oemReference,

        // Sub-scores 0..1 (from Gemini)
        Double visualMatch,
        Double partTypeMatch,
        Double vehicleMatch,
        Double shapeMatch,
        Double descriptionMatch,
        List<String> contradictions,

        // Computed by the backend, 0..100
        Double matchingScore,
        boolean selected,
        String yearCheck,
        String oemCheck
) {
    public LensCandidateDTO withScore(double score, boolean selected) {
        return new LensCandidateDTO(index, lens, partName, vehicleBrand, vehicleModel,
                generation, yearStart, yearEnd, oemReference,
                visualMatch, partTypeMatch, vehicleMatch, shapeMatch, descriptionMatch,
                contradictions, score, selected, yearCheck, oemCheck);
    }

    public LensCandidateDTO withChecks(String yearCheck, String oemCheck, List<String> contradictions) {
        return new LensCandidateDTO(index, lens, partName, vehicleBrand, vehicleModel,
                generation, yearStart, yearEnd, oemReference,
                visualMatch, partTypeMatch, vehicleMatch, shapeMatch, descriptionMatch,
                contradictions, matchingScore, selected, yearCheck, oemCheck);
    }
}