package org.example.backend.service;

import org.example.backend.service.VehicleCompatibilityService.YearCompatibility;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class VehicleCompatibilityServiceTest {

    private final VehicleCompatibilityService service = new VehicleCompatibilityService();

    @Test
    void insideAndOutsideRange() {
        assertEquals(YearCompatibility.COMPATIBLE, service.checkYear(2018, 2013, 2020));
        assertEquals(YearCompatibility.COMPATIBLE, service.checkYear(2013, 2013, 2020));
        assertEquals(YearCompatibility.INCOMPATIBLE, service.checkYear(2022, 2013, 2020));
    }

    @Test
    void missingOrImplausibleIsUnknown() {
        assertEquals(YearCompatibility.UNKNOWN, service.checkYear(null, 2013, 2020));
        assertEquals(YearCompatibility.UNKNOWN, service.checkYear(2018, 2013, null));
        assertEquals(YearCompatibility.UNKNOWN, service.checkYear(2018, 20, 2020));
    }
}