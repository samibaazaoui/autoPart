package org.example.backend.service;

import lombok.RequiredArgsConstructor;

import org.example.backend.dto.AnalysisResultDTO;
import org.example.backend.dto.ProviderResultDTO;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;

import java.util.List;

@Service
@RequiredArgsConstructor
public class AnalysisResultService {

    private final WebClient webClient;

    @Value("${ai.python.url}")
    private String pythonUrl;

    public AnalysisResultDTO merge(
            List<ProviderResultDTO> results
    ) {

        return webClient.post()
                .uri(pythonUrl + "/merge")
                .bodyValue(results)
                .retrieve()
                .bodyToMono(AnalysisResultDTO.class)
                .block();
    }
}