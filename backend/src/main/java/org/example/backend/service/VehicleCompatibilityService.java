package org.example.backend.service;

import org.springframework.stereotype.Service;

import java.time.Year;

@Service
public class VehicleCompatibilityService {

    public enum YearCompatibility { COMPATIBLE, INCOMPATIBLE, UNKNOWN }

    public YearCompatibility checkYear(
            Integer vehicleYear,
            Integer startYear,
            Integer endYear
    ) {

        // Missing or implausible data => UNKNOWN
        if (!plausible(vehicleYear)
                || !plausible(startYear)
                || !plausible(endYear)) {

            return YearCompatibility.UNKNOWN;
        }

        int from = Math.min(startYear, endYear);
        int to = Math.max(startYear, endYear);

        return vehicleYear >= from && vehicleYear <= to
                ? YearCompatibility.COMPATIBLE
                : YearCompatibility.INCOMPATIBLE;
    }
    // Guards against hallucinated values such as 20 or 99999
    private boolean plausible(Integer year) {
        return year != null && year >= 1950 && year <= Year.now().getValue() + 2;
    }
}