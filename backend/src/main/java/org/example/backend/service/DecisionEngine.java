package org.example.backend.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class DecisionEngine {

    @Value("${analysis.threshold.high:85}")
    private double high;

    @Value("${analysis.threshold.manual:70}")
    private double manual;

    public String decide(double score) {
        if (score >= high) return "HIGH_CONFIDENCE";
        if (score >= manual) return "MANUAL_VALIDATION";
        return "LOW_CONFIDENCE";
    }

    /** A candidate counts as a real match only from the manual-validation threshold up. */
    public boolean isConfirmed(double score) {
        return score >= manual;
    }
}