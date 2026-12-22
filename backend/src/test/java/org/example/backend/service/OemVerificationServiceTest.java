package org.example.backend.service;

import org.example.backend.service.OemVerificationService.OemMatch;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class OemVerificationServiceTest {

    private final OemVerificationService service = new OemVerificationService();

    @Test
    void formattingIsIgnored() {
        assertEquals(OemMatch.EXACT, service.compare("5E0 821 105", "5e0-821-105"));
    }

    @Test
    void differentNumbersAreDifferent() {
        assertEquals(OemMatch.DIFFERENT, service.compare("5E0821105", "5E0821106"));
    }

    @Test
    void revisionSuffixIsSameBase() {
        assertEquals(OemMatch.SAME_BASE, service.compare("5E0821105", "5E0821105A"));
    }

    @Test
    void missingOrInvalidIsUnknown() {
        assertEquals(OemMatch.UNKNOWN, service.compare(null, "5E0821105"));
        assertEquals(OemMatch.UNKNOWN, service.compare("ABC", "5E0821105"));
        assertNull(service.normalize("Original"));
    }
}