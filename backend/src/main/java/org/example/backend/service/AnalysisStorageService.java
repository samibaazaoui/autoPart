package org.example.backend.service;

import org.example.backend.dto.AnalysisStatus;
import org.example.backend.dto.BatchAnalysisResultDTO;
import org.example.backend.dto.BatchItemDTO;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;import lombok.RequiredArgsConstructor;

import org.example.backend.dto.AnalysisResultDTO;
import org.example.backend.entity.PieceAnalysis;
import org.example.backend.entity.User;
import org.example.backend.repository.PieceAnalysisRepository;
import org.example.backend.repository.UserRepository;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AnalysisStorageService {

    private final PieceAnalysisRepository analysisRepository;
    private final UserRepository userRepository;
    private final JsonMapper objectMapper;
    @Transactional
    public PieceAnalysis save(
            BatchAnalysisResultDTO result,
            String email
    ) {
        try {
            User user = userRepository.findByEmail(email)
                    .orElseThrow(() ->
                            new ResponseStatusException(
                                    HttpStatus.NOT_FOUND,
                                    "User not found"
                            )
                    );

            PieceAnalysis analysis = PieceAnalysis.builder()
                    .user(user)
                    .resultJson(objectMapper.writeValueAsString(result))
                    .status((result.succeeded() == 0
                            ? AnalysisStatus.FAILED
                            : AnalysisStatus.PENDING_VALIDATION).name())                    .build();

            return analysisRepository.save(analysis);

        } catch (Exception e) {
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Unable to save analysis"
            );
        }
    }

    @Transactional(readOnly = true)
    public BatchAnalysisResultDTO getResult(
            UUID analysisId,
            String email
    ) {
        try {
            User user = userRepository.findByEmail(email)
                    .orElseThrow(() ->
                            new ResponseStatusException(
                                    HttpStatus.NOT_FOUND,
                                    "User not found"
                            )
                    );

            PieceAnalysis analysis =
                    analysisRepository.findByIdAndUser_Id(
                            analysisId,
                            user.getId()
                    ).orElseThrow(() ->
                            new ResponseStatusException(
                                    HttpStatus.NOT_FOUND,
                                    "Analysis not found"
                            )
                    );

            JsonNode node = objectMapper.readTree(analysis.getResultJson());

// New format: already a batch
            if (node.has("items")) {
                return objectMapper.treeToValue(node, BatchAnalysisResultDTO.class);
            }

          // Legacy format: single AnalysisResultDTO wrapped into a batch of 1
            AnalysisResultDTO legacy =
                    objectMapper.treeToValue(node, AnalysisResultDTO.class);

            return new BatchAnalysisResultDTO(
                    1,
                    legacy.success() ? 1 : 0,
                    legacy.success() ? 0 : 1,
                    List.of(new BatchItemDTO(0, legacy))
            );

        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Unable to read analysis"
            );
        }
    }
    @Transactional(readOnly = true)
    public String getStatus(UUID analysisId, String email) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));

        return analysisRepository.findByIdAndUser_Id(analysisId, user.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Analysis not found"))
                .getStatus();
    }
}
