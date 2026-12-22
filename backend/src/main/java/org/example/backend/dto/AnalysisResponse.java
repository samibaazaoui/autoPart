package org.example.backend.dto;

import java.util.UUID;

public record AnalysisResponse(
        UUID analysisId,
        String status,
        BatchAnalysisResultDTO result
) {}
