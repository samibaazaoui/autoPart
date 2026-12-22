package org.example.backend.service;

import org.springframework.stereotype.Service;

import java.util.Locale;

@Service
public class OemVerificationService {

    public enum OemMatch { EXACT, SAME_BASE, DIFFERENT, UNKNOWN }

    /** Uppercase alphanumerics only. Returns null when the value cannot be a part number. */
    public String normalize(String oem) {
        if (oem == null) return null;

        String key = oem.replaceAll("[^A-Za-z0-9]", "").toUpperCase(Locale.ROOT);

        if (key.length() < 5 || !key.matches(".*\\d.*")) return null;

        return key;
    }

    public OemMatch compare(String visualOem, String candidateOem) {

        String a = normalize(visualOem);
        String b = normalize(candidateOem);

        if (a == null || b == null) return OemMatch.UNKNOWN;
        if (a.equals(b)) return OemMatch.EXACT;

        String shorter = a.length() <= b.length() ? a : b;
        String longer = a.length() <= b.length() ? b : a;

        // Same base number, different revision/colour suffix (heuristic)
        if (longer.startsWith(shorter) && longer.length() - shorter.length() <= 2) {
            return OemMatch.SAME_BASE;
        }

        return OemMatch.DIFFERENT;
    }
}
