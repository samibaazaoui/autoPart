package org.example.backend.service;

import jakarta.annotation.PreDestroy;

import org.example.backend.dto.AnalysisResultDTO;
import org.example.backend.dto.BatchAnalysisResultDTO;
import org.example.backend.dto.BatchItemDTO;
import org.example.backend.dto.LensCandidateDTO;
import org.example.backend.dto.LensResultDTO;
import org.example.backend.dto.ProviderResultDTO;
import org.example.backend.provider.VisionAAdapter;
import org.example.backend.provider.VisionBAdapter;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Service
public class HybridAnalysisService {

    private static final int MAX_IMAGES = 1000;

    private final VisionAAdapter visionAAdapter;
    private final VisionBAdapter visionBAdapter;
    private final ExecutorService batchExecutor;

    // Nombre d'analyses en parallèle : variable ANALYSIS_THREADS (6 par défaut)
    public HybridAnalysisService(VisionAAdapter visionAAdapter,
                                 VisionBAdapter visionBAdapter,
                                 @Value("${ANALYSIS_THREADS:6}") int threads) {
        this.visionAAdapter = visionAAdapter;
        this.visionBAdapter = visionBAdapter;
        this.batchExecutor = Executors.newFixedThreadPool(Math.max(1, threads));
    }

    public AnalysisResultDTO analyze(List<byte[]> images) {
        return analyze(images, null);
    }

    public AnalysisResultDTO analyze(List<byte[]> images, Integer vehicleYear) {
        return analyze(images, vehicleYear, () -> {});
    }

    public AnalysisResultDTO analyze(List<byte[]> images, Integer vehicleYear, Runnable step) {
        return analyze(images, vehicleYear, () -> {}, step);
    }

    // checkCancelled lève CancellationException si l'utilisateur a arrêté l'analyse
    private AnalysisResultDTO analyze(List<byte[]> images, Integer vehicleYear,
                                      Runnable checkCancelled, Runnable step) {

        if (images == null || images.isEmpty()) {
            throw new IllegalArgumentException("No image provided");
        }

        List<ProviderResultDTO> providers = new ArrayList<>();

        // STEP 1: Google Lens analysis
        checkCancelled.run();
        ProviderResultDTO lensResult = visionBAdapter.analyze(images);

        providers.add(lensResult);

        List<LensResultDTO> lensResults =
                lensResult != null && lensResult.success()
                        && lensResult.lensResults() != null
                        ? lensResult.lensResults()
                        : List.of();
        step.run();

        // STEP 2: Gemini analyzes images and compares Lens results
        checkCancelled.run();
        ProviderResultDTO geminiResult =
                visionAAdapter.analyzeWithLens(images, lensResults, vehicleYear);

        providers.add(geminiResult);
        step.run();

        // STEP 3: Prepare warnings
        List<String> warnings = new ArrayList<>();

        if (lensResult == null || !lensResult.success()) {
            warnings.add("Google Lens search failed: "
                    + (lensResult == null ? "No response" : lensResult.error()));
        }

        if (lensResults.isEmpty()) {
            warnings.add("No Google Lens results available");
        }

        // STEP 4: Check Gemini result
        if (geminiResult == null || !geminiResult.success()) {

            warnings.add("Gemini analysis failed: "
                    + (geminiResult == null ? "No response" : geminiResult.error()));

            return new AnalysisResultDTO(
                    "VISION_A",
                    false,
                    null, null, null, null, null,
                    0.0,
                    null,
                    null,
                    0.0,
                    null,
                    providers,
                    warnings,
                    List.of(),
                    null,
                    false,
                    null
            );
        }

        // STEP 5: Selection warnings
        if (geminiResult.selectionMethod() == null) {
            warnings.add("Gemini did not provide a selection method");
        }

        boolean fallback = "BEST_CANDIDATE_LOW_CONFIDENCE"
                .equals(geminiResult.selectionMethod());

        if (fallback) {
            warnings.add("Best Lens candidate is below the confirmation threshold; manual validation required.");
        }

        if (geminiResult.candidates() != null && !geminiResult.candidates().isEmpty()) {

            LensCandidateDTO best = geminiResult.candidates().get(0);

            if ("INCOMPATIBLE".equals(best.yearCheck())) {
                warnings.add("Vehicle year is outside the production years of the selected candidate.");
            }

            if ("DIFFERENT".equals(best.oemCheck())) {
                warnings.add("The reference read on the part differs from the selected candidate's reference.");
            }
        }

        // STEP 6: Build final result
        return new AnalysisResultDTO(
                "VISION_A",
                true,
                geminiResult.reference(),
                geminiResult.name(),
                geminiResult.brand(),
                geminiResult.model(),
                geminiResult.description(),
                geminiResult.confidence(),
                geminiResult.visualAnalysis(),
                geminiResult.selectedLensResult(),
                geminiResult.matchScore(),
                geminiResult.selectionMethod(),
                providers,
                warnings,
                geminiResult.candidates(),
                geminiResult.decision(),
                fallback,
                fallback ? "No Lens candidate reached the confirmation threshold" : null
        );
    }

    @PreDestroy
    public void shutdown() {
        batchExecutor.shutdown();
    }

    // ==========================================
    // BATCH: one distinct part per image
    // ==========================================

    public BatchAnalysisResultDTO analyzeBatch(List<byte[]> images) {
        return analyzeBatch(images, null);
    }

    public BatchAnalysisResultDTO analyzeBatch(List<byte[]> images, Integer vehicleYear) {
        return analyzeBatch(images, vehicleYear, () -> {});
    }

    public BatchAnalysisResultDTO analyzeBatch(List<byte[]> images, Integer vehicleYear, Runnable step) {
        return analyzeBatch(images, vehicleYear, () -> {}, step);
    }

    public BatchAnalysisResultDTO analyzeBatch(List<byte[]> images, Integer vehicleYear,
                                               Runnable checkCancelled, Runnable step) {
        if (images == null || images.isEmpty()) {
            throw new IllegalArgumentException("No image provided");
        }

        if (images.size() > MAX_IMAGES) {
            throw new IllegalArgumentException("Maximum " + MAX_IMAGES + " images allowed");
        }

        List<CompletableFuture<BatchItemDTO>> futures = new ArrayList<>();

        for (int i = 0; i < images.size(); i++) {

            final int index = i;
            final byte[] image = images.get(i);

            futures.add(CompletableFuture.supplyAsync(
                    () -> new BatchItemDTO(index,
                            analyzeSafely(image, vehicleYear, checkCancelled, step)),
                    batchExecutor
            ));
        }

        // Attend la fin de toutes les tâches, même après une annulation
        try {
            CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new)).join();
        } catch (CompletionException e) {
            if (e.getCause() instanceof CancellationException cancelled) {
                throw cancelled;
            }
            throw e;
        }

        // The futures list keeps the original order of the uploaded images
        List<BatchItemDTO> items = futures.stream()
                .map(CompletableFuture::join)
                .toList();

        int succeeded = (int) items.stream()
                .filter(item -> item.result().success())
                .count();

        return new BatchAnalysisResultDTO(
                items.size(),
                succeeded,
                items.size() - succeeded,
                items
        );
    }

    // One failing part must never break the whole batch, sauf en cas d'annulation
    private AnalysisResultDTO analyzeSafely(byte[] image, Integer vehicleYear,
                                            Runnable checkCancelled, Runnable step) {

        try {

            return analyze(List.of(image), vehicleYear, checkCancelled, step);

        } catch (CancellationException e) {

            throw e;

        } catch (Exception e) {

            return new AnalysisResultDTO(
                    "VISION_A",
                    false,
                    null, null, null, null, null,
                    0.0,
                    null,
                    null,
                    0.0,
                    "ERROR",
                    List.of(),
                    List.of("Analysis failed: " + e.getMessage()),
                    List.of(),
                    null,
                    false,
                    null
            );
        }
    }
}