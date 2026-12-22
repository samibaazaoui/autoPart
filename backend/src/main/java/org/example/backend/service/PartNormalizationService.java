package org.example.backend.service;

import org.springframework.stereotype.Service;

import java.text.Normalizer;
import java.util.*;

@Service
public class PartNormalizationService {

    public record PartKey(String part, String position, String side) {
        public String asKey() {
            return (part == null ? "unknown" : part) + "|"
                    + (position == null ? "-" : position) + "|"
                    + (side == null ? "-" : side);
        }
    }

    public enum PartMatch {
        EXACT,
        SAME_PART_POSITION_UNKNOWN,
        SAME_PART_DIFFERENT_POSITION,
        DIFFERENT_PART,
        UNKNOWN
    }

    private record Alias(String text, String canonical) {}

    private record Extraction(String value, String rest) {}

    // ==========================================
    // DICTIONARIES (canonical key -> synonyms)
    // Aliases are cleaned at startup, so accents and case do not matter here.
    // TODO: move to a resource file or a table once the list grows.
    // ==========================================


    private static final Map<String, List<String>> PARTS = Map.ofEntries(

            Map.entry("fender", List.of(
                    "aile", "ailes",
                    "fender", "fenders", "wing", "wings", "quarter panel",
                    "blotnik"
            )),

            Map.entry("mudguard", List.of(
                    "pare boue", "pare boues", "garde boue", "garde boues",
                    "bavette", "bavettes", "mudguard", "mudguards", "mud guard",
                    "mud flap", "mud flaps", "splash guard"
            )),

            Map.entry("bumper", List.of(
                    "pare choc", "pare chocs", "parechoc", "parechocs",
                    "bumper", "bumpers", "bumper cover", "fascia",
                    "paragolpe", "paragolpes", "zderzak", "프론트범퍼"
            )),

            Map.entry("headlight", List.of(
                    "phare", "phares", "phare avant", "optique",
                    "optique avant", "feu avant", "feux avant",
                    "headlight", "headlights", "headlamp", "headlamps",
                    "head lamp", "head light", "front light", "front lamp",
                    "projecteur principal", "projecteur principal auto",
                    "projecteur", "faro delantero"
            )),

            Map.entry("taillight", List.of(
                    "feu arriere", "feux arriere", "feu ar", "feux ar",
                    "phare arriere", "phares arriere", "optique arriere",
                    "feu de coffre", "tail light", "tail lights",
                    "tail lamp", "tail lamps", "taillight", "taillights",
                    "rear light", "rear lights", "rear lamp", "rear lamps",
                    "back light", "back lamp", "back lights", "back lamps",
                    "faro trasero", "tail"
            )),

            Map.entry("brakelight", List.of(
                    "feu stop", "feux stop", "troisieme feu stop",
                    "feu de freinage", "brake light", "brake lights",
                    "stop light", "stop lamp", "third brake light",
                    "high mount brake light"
            )),

            Map.entry("indicator", List.of(
                    "clignotant", "clignotants", "repetiteur",
                    "repeteur lateral", "indicator", "indicators",
                    "turn signal", "turn signals", "turn light",
                    "blinker", "blinkers", "signal light", "side marker"
            )),

            Map.entry("foglight", List.of(
                    "antibrouillard", "anti brouillard", "phare antibrouillard",
                    "feu antibrouillard", "feu de brouillard",
                    "fog light", "fog lights", "fog lamp", "fog lamps"
            )),

            Map.entry("reverselight", List.of(
                    "feu de recul", "feux de recul", "reverse light",
                    "reverse lamp", "backup light", "backup lamp",
                    "back up light"
            )),

            Map.entry("mirror", List.of(
                    "retroviseur", "retroviseurs", "retro", "retros",
                    "mirror", "mirrors", "wing mirror", "side mirror",
                    "door mirror", "rear view mirror", "rearview mirror",
                    "mirror glass", "mirror cover"
            )),

            Map.entry("hood", List.of(
                    "capot", "capot moteur", "hood", "bonnet", "engine hood"
            )),

            Map.entry("trunk", List.of(
                    "coffre", "hayon", "malle", "malle arriere",
                    "trunk", "trunk lid", "tailgate", "boot",
                    "boot lid", "deck lid", "liftgate"
            )),

            Map.entry("door", List.of(
                    "porte", "portes", "portiere", "door", "doors",
                    "door panel"
            )),

            Map.entry("grille", List.of(
                    "calandre", "grille", "grill", "grille calandre",
                    "front grille", "radiator grille", "grille de calandre"
            )),

            Map.entry("windshield", List.of(
                    "pare brise", "parebrise", "windshield",
                    "windscreen", "front glass"
            )),

            Map.entry("wheel", List.of(
                    "jante", "jantes", "roue", "roues",
                    "wheel", "wheels", "rim", "rims", "alloy wheel"
            )),

            Map.entry("wheelcover", List.of(
                    "enjoliveur", "enjoliveurs", "wheel cover",
                    "hubcap", "hub cap", "wheel cap"
            )),

            Map.entry("bumperreinforcement", List.of(
                    "renfort de pare choc", "renfort de pare chocs",
                    "renfort pare choc", "renfort",
                    "bumper reinforcement", "reinforcement bar",
                    "impact bar", "rebar", "impact absorber",
                    "absorber", "bumper beam"
            )),

            Map.entry("trailerlight", List.of(
                    "feux pour remorque",
                    "feu pour remorque",
                    "trailer light"
            ))
    );


    private static final Map<String, List<String>> POSITIONS = Map.of(
            "front", List.of(
                    "avant", "av", "front", "أمامي",
                    "delantero"
            ),
            "rear", List.of(
                    "arriere", "ar", "rear", "back", "خلفي",
                    "trasero"
            )
    );

    // "driver side" / "passenger side" are deliberately NOT mapped:
    // they depend on the country (left- or right-hand drive).
    private static final Map<String, List<String>> SIDES = Map.of(
            "right", List.of("droit", "droite", "droits", "right", "rh", "يمين", "أيمن"),
            "left", List.of("gauche", "gauches", "left", "lh", "يسار", "أيسر")
    );

    private static final Map<String, String> BRAND_ALIASES = Map.of(
            "vw", "volkswagen",
            "mercedes benz", "mercedes",
            "benz", "mercedes",
            "벤츠", "mercedes",
            "chevy", "chevrolet"
    );

    private static final List<Alias> PART_ALIASES = buildAliases(PARTS);
    private static final List<Alias> POSITION_ALIASES = buildAliases(POSITIONS);
    private static final List<Alias> SIDE_ALIASES = buildAliases(SIDES);

    // Longest aliases first, so "wing mirror" wins over "wing"
    private static List<Alias> buildAliases(Map<String, List<String>> source) {
        List<Alias> out = new ArrayList<>();
        source.forEach((canonical, aliases) ->
                aliases.forEach(a -> out.add(new Alias(clean(a), canonical))));
        out.sort(Comparator.comparingInt((Alias a) -> a.text().length()).reversed());
        return List.copyOf(out);
    }

    // ==========================================
    // TEXT CLEANING
    // ==========================================

    /** Lowercase, strip accents/diacritics, punctuation becomes a space, collapse spaces. */
    public static String clean(String value) {
        if (value == null) return "";

        return Normalizer.normalize(value, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")                 // accents + Arabic diacritics
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{N}\\s]", " ")    // keeps Latin and Arabic letters
                .replaceAll("\\s+", " ")
                .trim();
    }

    // ==========================================
    // PART PARSING
    // ==========================================

    public PartKey parse(String raw) {
        String text = " " + clean(raw) + " ";

        Extraction part = extract(text, PART_ALIASES);
        Extraction position = extract(part.rest(), POSITION_ALIASES);
        Extraction side = extract(position.rest(), SIDE_ALIASES);

        return new PartKey(part.value(), position.value(), side.value());
    }

    // Whole-word match only (padded with spaces), so "ar" never matches inside "pare"
    private Extraction extract(String text, List<Alias> aliases) {
        for (Alias a : aliases) {
            String needle = " " + a.text() + " ";

            if (text.contains(needle)) {
                return new Extraction(
                        a.canonical(),
                        text.replace(needle, " ")
                );
            }
        }

        // No alias found
        return new Extraction(null, text);
    }

    // ==========================================
    // COMPARISON
    // ==========================================

    public PartMatch compare(PartKey a, PartKey b) {

        if (a.part() == null || b.part() == null) return PartMatch.UNKNOWN;
        if (!a.part().equals(b.part())) return PartMatch.DIFFERENT_PART;

        if (conflict(a.position(), b.position()) || conflict(a.side(), b.side())) {
            return PartMatch.SAME_PART_DIFFERENT_POSITION;
        }

        boolean same = Objects.equals(a.position(), b.position())
                && Objects.equals(a.side(), b.side());

        return same ? PartMatch.EXACT : PartMatch.SAME_PART_POSITION_UNKNOWN;
    }

    private boolean conflict(String x, String y) {
        return x != null && y != null && !x.equals(y);
    }

    // ==========================================
    // BRAND / MODEL
    // ==========================================

    public String normalizeBrand(String value) {
        String c = clean(value);
        return BRAND_ALIASES.getOrDefault(c, c);
    }

    // Generation is a separate field (generation/yearStart/yearEnd): the model stays plain.
    public String normalizeModel(String value) {
        return clean(value);
    }
}