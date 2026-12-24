package org.example.backend.controller;

import lombok.RequiredArgsConstructor;

import org.example.backend.dto.*;
import org.example.backend.entity.PieceAnalysis;

import org.example.backend.service.*;

import jakarta.validation.constraints.NotEmpty;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CancellationException;

@RestController
@RequestMapping("/api/analyses")
@RequiredArgsConstructor
public class AnalysisController {

    private final HybridAnalysisService hybridAnalysisService;

    private final AnalysisResultService analysisResultService;

    private final AnalysisStorageService storageService;

    private final PieceService pieceService;

    private final ProgressService progressService;

    private final AnalysisCancellationService cancellation;


    private final JobStatusService jobStatus;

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
            @RequestParam(value = "jobId", defaultValue = "") String jobId,
            Authentication authentication
    ) {

        if (files == null || files.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Upload at least one image");
        }

        if (files.size() > 1000) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Maximum 1000 images");
        }

        if (vehicleYear != null
                && (vehicleYear < 1950 || vehicleYear > java.time.Year.now().getValue() + 1)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Invalid vehicleYear");
        }

        String key = jobKey(authentication, jobId);

        jobStatus.running(key);

        try {

            // STEP 1: Convert images to byte arrays
            cancellation.check(key);
            List<byte[]> images = files.stream()
                    .map(this::readImage)
                    .toList();

            // STEP 2: Analyze, en vérifiant l'annulation à chaque étape
            progressService.start(key, images.size());
            cancellation.check(key);

            BatchAnalysisResultDTO result = hybridAnalysisService.analyzeBatch(
                    images, vehicleYear,
                    () -> cancellation.check(key),   // avant chaque appel Lens et Gemini
                    () -> progressService.step(key)  // après chaque appel
            );

            // STEP 3: Save (plus annulable à partir d'ici)
            cancellation.startSaving(key);
            progressService.saving(key);
            PieceAnalysis analysis = storageService.save(result, authentication.getName());

            jobStatus.done(key, analysis.getId());

            return new AnalysisResponse(
                    analysis.getId(),
                    analysis.getStatus(),
                    result
            );

        } catch (CancellationException e) {

            throw cancelled();

        } catch (ResponseStatusException e) {

            throw e;

        } catch (IllegalArgumentException e) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, e.getMessage());

        } catch (Exception e) {

            // L'annulation peut arriver enveloppée dans une autre exception
            if (cancellation.isCancelled(key)) {
                throw cancelled();
            }

            e.printStackTrace();

            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR, "Image analysis failed");

        } finally {
            progressService.remove(key);
            jobStatus.failIfRunning(key);
        }
    }

    // ==========================================
    // PROGRESS AND CANCEL
    // ==========================================

    @GetMapping("/progress/{jobId}")
    public java.util.Map<String, Object> progress(
            @PathVariable String jobId, Authentication authentication) {
        String key = jobKey(authentication, jobId);
        var job = jobStatus.get(key);

        var response = new java.util.HashMap<String, Object>();
        response.put("status", cancellation.isCancelled(key) ? "CANCELLED" : job.status());
        response.put("percent", "DONE".equals(job.status()) ? 100 : progressService.percent(key));
        response.put("analysisId", job.analysisId());
        return response;
    }

    @PostMapping("/cancel/{jobId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancel(@PathVariable String jobId, Authentication authentication) {
        if (!cancellation.cancel(jobKey(authentication, jobId))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Trop tard pour annuler");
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

        BatchAnalysisResultDTO result = storageService.getResult(
                id, authentication.getName());

        return new AnalysisResponse(
                id,
                storageService.getStatus(id, authentication.getName()),
                result
        );
    }

    // ==========================================
    // VALIDATE OR REJECT ANALYSIS
    // ==========================================

    @PostMapping("/{id}/validate")
    public PieceResponse validateAnalysis(
            @PathVariable UUID id,
            @jakarta.validation.Valid
            @RequestBody PieceValidationRequest request,
            Authentication authentication
    ) {
        return pieceService.createFromAnalysis(
                id, request, authentication.getName());
    }

    @PostMapping("/{id}/reject")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void rejectAnalysis(
            @PathVariable UUID id,
            Authentication authentication
    ) {
        pieceService.rejectAnalysis(id, authentication.getName());
    }

    // ==========================================
    // HELPERS
    // ==========================================

    private String jobKey(Authentication authentication, String jobId) {
        return authentication.getName() + ":" + jobId;
    }

    private ResponseStatusException cancelled() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "Analyse annulée");
    }

    private byte[] readImage(MultipartFile file) {

        if (file.isEmpty()) {
            throw new IllegalArgumentException("Empty image");
        }

        if (file.getSize() > 5 * 1024 * 1024) {
            throw new IllegalArgumentException("Image exceeds 5MB");
        }

        String contentType = file.getContentType();

        if (contentType == null
                || !List.of("image/jpeg", "image/png", "image/webp").contains(contentType)) {
            throw new IllegalArgumentException("Unsupported image format");
        }

        try {
            return file.getBytes();
        } catch (IOException e) {
            throw new RuntimeException("Cannot read uploaded image", e);
        }
    }
}