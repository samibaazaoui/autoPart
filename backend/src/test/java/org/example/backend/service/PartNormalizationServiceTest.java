package org.example.backend.service;

import org.example.backend.service.PartNormalizationService.PartMatch;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PartNormalizationServiceTest {

    private final PartNormalizationService service = new PartNormalizationService();

    @Test
    void allVariantsGiveTheSameKey() {
        for (String v : List.of(
                "Aile avant droite",
                "Aile droite avant",
                "AILE AVANT-DROITE",
                "Front Right Fender",
                "Fender front RH")) {
            assertEquals("fender|front|right", service.parse(v).asKey(), v);
        }
    }

    @Test
    void hyphenIsASeparator() {
        assertEquals("bumper|front|-", service.parse("Pare-chocs avant").asKey());
    }

    @Test
    void longestAliasWins() {
        assertEquals("mirror|-|left", service.parse("Wing mirror left").asKey());
    }

    @Test
    void sideWithoutPositionIsKeptUnknown() {
        assertEquals("fender|-|right", service.parse("Fender RH").asKey());
    }

    @Test
    void leftAndRightAreDifferentPositions() {
        var right = service.parse("Aile avant droite");
        var left = service.parse("Aile avant gauche");
        assertEquals(PartMatch.SAME_PART_DIFFERENT_POSITION, service.compare(right, left));
    }

    @Test
    void differentPartsAndUnknowns() {
        assertEquals(PartMatch.DIFFERENT_PART,
                service.compare(service.parse("Aile avant droite"), service.parse("Phare avant droit")));
        assertEquals(PartMatch.UNKNOWN,
                service.compare(service.parse("truc bizarre"), service.parse("Aile avant droite")));
    }

    @Test
    void brandAliases() {
        assertEquals("volkswagen", service.normalizeBrand("VW"));
        assertEquals("mercedes", service.normalizeBrand("Mercedes-Benz"));
        assertEquals("skoda", service.normalizeBrand("Škoda"));
    }
}