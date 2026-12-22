package org.example.backend.dto;

public record BatchItemDTO(
        int index,
        AnalysisResultDTO result
) {}