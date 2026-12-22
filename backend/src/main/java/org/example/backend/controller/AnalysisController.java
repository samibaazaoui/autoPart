
package org.example.backend.controller;

import lombok.RequiredArgsConstructor;

import org.example.backend.dto.*;
import org.example.backend.entity.PieceAnalysis;

import org.example.backend.service.HybridAnalysisService;
import org.example.backend.service.AnalysisResultService;
import org.example.backend.service.AnalysisStorageService;
import org.example.backend.service.PieceService;

import jakarta.validation.constraints.NotEmpty;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/analyses")
@RequiredArgsConstructor
public class AnalysisController {

    private final HybridAnalysisService hybridAnalysisService;

    private final AnalysisResultService analysisResultService;

    private final AnalysisStorageService storageService;

    private final PieceService pieceService;

    // ==========================================
    // UPLOAD AND ANALYZE
    // ==========================================

    @PostMapping(
            value = "/upload",
            consumes = "multipart/form-data"
    )
    @ResponseStatus(HttpStatus.CREATED)
    public AnalysisResponse analyze(

            @RequestParam("files")
            @NotEmpty
            List<MultipartFile> files,
            @RequestParam(value = "vehicleYear", required = false)
            Integer vehicleYear,

            Authentication authentication

    ) {

        if (files == null || files.isEmpty()) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Upload at least one image"
            );
        }

        if (files.size() > 1000) {

            if (vehicleYear != null
                    && (vehicleYear < 1950 || vehicleYear > java.time.Year.now().getValue() + 1)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid vehicleYear ou depasse 1000 images");
            }
        }

        try {

            // STEP 1: Convert images to byte arrays

            List<byte[]> images = files.stream()
                    .map(file -> {

                        try {

                            if (file.isEmpty()) {
                                throw new IllegalArgumentException(
                                        "Empty image"
                                );
                            }

                            if (file.getSize() > 5 * 1024 * 1024) {
                                throw new IllegalArgumentException(
                                        "Image exceeds 5MB"
                                );
                            }

                            String contentType = file.getContentType();

                            if (contentType == null ||
                                    !List.of(
                                            "image/jpeg",
                                            "image/png",
                                            "image/webp"
                                    ).contains(contentType)) {

                                throw new IllegalArgumentException(
                                        "Unsupported image format"
                                );
                            }

                            return file.getBytes();

                        } catch (IOException e) {

                            throw new RuntimeException(
                                    "Cannot read uploaded image",
                                    e
                            );
                        }

                    })
                    .toList();

            // STEP 2: Execute AI providers

            BatchAnalysisResultDTO result =
                    hybridAnalysisService.analyzeBatch(images,vehicleYear);

            // STEP 5: Save analysis

            PieceAnalysis analysis = storageService.save(
                    result,
                    authentication.getName()
            );

            // STEP 6: Return response

            return new AnalysisResponse(
                    analysis.getId(),
                    analysis.getStatus(),
                    result
            );

        } catch (ResponseStatusException e) {

            throw e;

        } catch (IllegalArgumentException e) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    e.getMessage()
            );

        } catch (Exception e) {

            e.printStackTrace();

            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Image analysis failed"
            );
        }
    }

    // ==========================================
    // GET ANALYSIS
    // ==========================================

    @GetMapping("/{id}")
    public AnalysisResponse getAnalysis(

            @PathVariable UUID id,

            Authentication authentication

    ) {

        BatchAnalysisResultDTO  result = storageService.getResult(
                id,
                authentication.getName()
        );

        return new AnalysisResponse(
                id,
                storageService.getStatus(id, authentication.getName()),                result
        );
    }

    // ==========================================
    // VALIDATE ANALYSIS
    // ==========================================

    @PostMapping("/{id}/validate")
    public PieceResponse validateAnalysis(

            @PathVariable UUID id,

            @jakarta.validation.Valid
            @RequestBody PieceValidationRequest request,

            Authentication authentication

    ) {

        return pieceService.createFromAnalysis(
                id,
                request,
                authentication.getName()
        );
    }
    @PostMapping("/{id}/reject")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void rejectAnalysis(
            @PathVariable UUID id,
            Authentication authentication
    ) {
        pieceService.rejectAnalysis(id, authentication.getName());
    }
}
