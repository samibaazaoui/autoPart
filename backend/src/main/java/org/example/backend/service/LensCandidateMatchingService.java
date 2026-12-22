package org.example.backend.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.backend.dto.LensCandidateDTO;
import org.example.backend.dto.PartIdentificationDTO;
import org.example.backend.service.PartNormalizationService.PartKey;
import org.springframework.stereotype.Service;

import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class LensCandidateMatchingService {

    private static final double W_VISUAL = 0.35;
    private static final double W_TYPE = 0.25;
    private static final double W_VEHICLE = 0.20;
    private static final double W_SHAPE = 0.15;
    private static final double W_DESCRIPTION = 0.05;

    private final PartNormalizationService normalizer;

    public double score(LensCandidateDTO c, double partType, double vehicle) {
        double s = W_VISUAL * n(c.visualMatch())
                + W_TYPE * partType
                + W_VEHICLE * vehicle
                + W_SHAPE * n(c.shapeMatch())
                + W_DESCRIPTION * n(c.descriptionMatch());
        return Math.round(s * 1000.0) / 10.0; // 0..100, one decimal
    }

    /** Scores, sorts descending, and flags the best candidate as selected. */
    public List<LensCandidateDTO> rank(
            List<LensCandidateDTO> candidates,
            PartIdentificationDTO visual
    ) {
        PartKey visualKey = normalizer.parse(visual == null ? null : visual.name());
        String visualBrand = normalizer.normalizeBrand(visual == null ? null : visual.brand());

        if (visualKey.part() == null) {
            log.info("[MATCHING] Unresolved visual part name: '{}'",
                    visual == null ? null : visual.name());
        }

        List<LensCandidateDTO> ranked = new ArrayList<>(candidates.stream()

                .map(c -> c.withScore(
                        Math.max(
                                0.0,
                                score(c, adjustedPartType(c, visualKey), adjustedVehicle(c, visualBrand))
                                        - 5.0 * (
                                        c.contradictions() == null
                                                ? 0
                                                : c.contradictions().size()
                                )
                        ),
                        false))


                .sorted(Comparator.comparingDouble(
                                LensCandidateDTO::matchingScore).reversed()
                        .thenComparingInt((LensCandidateDTO c) ->
                                c.contradictions() == null
                                        ? 0
                                        : c.contradictions().size())
                        .thenComparing((LensCandidateDTO c) ->
                                c.oemReference() == null)
                        .thenComparing((LensCandidateDTO c) ->
                                c.generation() == null)
                        .thenComparing((LensCandidateDTO c) ->
                                c.vehicleModel() == null)
                        .thenComparingInt(LensCandidateDTO::index))
                .toList());

        if (!ranked.isEmpty()) {
            LensCandidateDTO best = ranked.get(0);
            ranked.set(0, best.withScore(best.matchingScore(), true));
        }
        return ranked;
    }

    // Caps only: normalization never increases a score
    private double adjustedPartType(LensCandidateDTO c, PartKey visualKey) {
        double v = n(c.partTypeMatch());
        PartKey candidateKey = normalizer.parse(c.partName());

        if (candidateKey.part() == null && c.partName() != null) {
            log.info("[MATCHING] Unresolved candidate part name: '{}'", c.partName());
        }

        return switch (normalizer.compare(visualKey, candidateKey)) {
            case DIFFERENT_PART -> Math.min(v, 0.2);
            case SAME_PART_DIFFERENT_POSITION -> Math.min(v, 0.5);
            default -> v;
        };
    }

    private double adjustedVehicle(LensCandidateDTO c, String visualBrand) {
        double v = n(c.vehicleMatch());
        String candidateBrand = normalizer.normalizeBrand(c.vehicleBrand());

        if (!visualBrand.isEmpty() && !candidateBrand.isEmpty()
                && !visualBrand.equals(candidateBrand)) {
            return Math.min(v, 0.3);
        }
        return v;
    }

    private double n(Double v) {
        return v == null ? 0.0 : Math.max(0.0, Math.min(1.0, v));
    }
}