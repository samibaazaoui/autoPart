package org.example.backend.service;

import lombok.RequiredArgsConstructor;
import org.example.backend.dto.LensCandidateDTO;
import org.example.backend.service.VehicleCompatibilityService.YearCompatibility;
import org.springframework.stereotype.Service;
import org.example.backend.service.OemVerificationService.OemMatch;

import java.util.*;

@Service
@RequiredArgsConstructor
public class CandidateVerificationService {

    private static final double OEM_EXACT = 15.0;
    private static final double OEM_SAME_BASE = 5.0;
    private static final double OEM_DIFFERENT = -10.0;


    // Starting values on the 0..100 score scale. To be calibrated in step 8.
    private static final double YEAR_COMPATIBLE = 5.0;
    private static final double YEAR_INCOMPATIBLE = -20.0;
    private final VehicleCompatibilityService compatibilityService;
    private final OemVerificationService oemService;
    public List<LensCandidateDTO> verify(
            List<LensCandidateDTO> candidates,
            Integer vehicleYear,
            String visualOem
    ) {
        if (candidates == null || candidates.isEmpty()) {
            return candidates;
        }

        List<LensCandidateDTO> out = new ArrayList<>();

        for (LensCandidateDTO c : candidates) {

            YearCompatibility year = compatibilityService.checkYear(
                    vehicleYear, c.yearStart(), c.yearEnd());
            OemMatch oem = oemService.compare(visualOem, c.oemReference());
            double adjust = switch (year) {
                case COMPATIBLE -> YEAR_COMPATIBLE;
                case INCOMPATIBLE -> YEAR_INCOMPATIBLE;
                case UNKNOWN -> 0.0;
            } + switch (oem) {
                case EXACT -> OEM_EXACT;
                case SAME_BASE -> OEM_SAME_BASE;
                case DIFFERENT -> OEM_DIFFERENT;
                case UNKNOWN -> 0.0;
            };

            List<String> notes = new ArrayList<>(
                    c.contradictions() == null ? List.of() : c.contradictions());

            if (year == YearCompatibility.INCOMPATIBLE) {
                notes.add("YEAR_INCOMPATIBLE: vehicle " + vehicleYear
                        + " outside " + c.yearStart() + "-" + c.yearEnd());
            }
            if (oem == OemMatch.DIFFERENT) {
                notes.add("OEM_DIFFERENT: visible " + visualOem
                        + " vs candidate " + c.oemReference());
            }

            double base = c.matchingScore() == null ? 0.0 : c.matchingScore();
            double score = Math.max(0.0, Math.min(100.0, base + adjust));
            score = Math.round(score * 10.0) / 10.0;

            out.add(c.withChecks(year.name(), oem.name(), notes)
                    .withScore(score, false));
        }

        out.sort(Comparator.comparingDouble(LensCandidateDTO::matchingScore).reversed());
        out.set(0, out.get(0).withScore(out.get(0).matchingScore(), true));

        return out;
    }
}