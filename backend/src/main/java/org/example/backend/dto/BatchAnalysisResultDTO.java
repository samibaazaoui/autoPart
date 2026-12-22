package org.example.backend.dto;

import java.util.List;

public record BatchAnalysisResultDTO(
        int total,
        int succeeded,
        int failed,
        List<BatchItemDTO> items
) {}