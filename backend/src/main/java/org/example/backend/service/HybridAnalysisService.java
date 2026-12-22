
package org.example.backend.service;

import lombok.RequiredArgsConstructor;

import org.example.backend.dto.AnalysisResultDTO;
import org.example.backend.dto.LensResultDTO;
import org.example.backend.dto.ProviderResultDTO;

import org.example.backend.provider.VisionAAdapter;
import org.example.backend.provider.VisionBAdapter;

import org.springframework.stereotype.Service;

import java.util.ArrayList;
import jakarta.annotation.PreDestroy;
import org.example.backend.dto.BatchAnalysisResultDTO;
import org.example.backend.dto.BatchItemDTO;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.List;
import org.example.backend.dto.LensCandidateDTO;

@Service
@RequiredArgsConstructor
public class HybridAnalysisService {

    private final VisionAAdapter visionAAdapter;
    private final VisionBAdapter visionBAdapter;
    private static final int MAX_IMAGES = 1000;

    // Limits concurrent SerpApi/Gemini calls to avoid quota bursts
    private static final int MAX_PARALLEL = 3;

    private final ExecutorService batchExecutor =
            Executors.newFixedThreadPool(MAX_PARALLEL);

    public AnalysisResultDTO analyze(List<byte[]> images) {
        return analyze(images, null);
    }
    public AnalysisResultDTO analyze(List<byte[]> images, Integer vehicleYear) {

        if (images == null || images.isEmpty()) {
            throw new IllegalArgumentException(
                    "No image provided"
            );
        }

        List<ProviderResultDTO> providers = new ArrayList<>();

        // STEP 1: Google Lens analysis

        ProviderResultDTO lensResult =
                visionBAdapter.analyze(images);

        providers.add(lensResult);

        List<LensResultDTO> lensResults =
                lensResult != null && lensResult.success()
                        && lensResult.lensResults() != null
                        ? lensResult.lensResults()
                        : List.of();

        // STEP 2: Gemini analyzes images and compares Lens results

        ProviderResultDTO geminiResult =
                visionAAdapter.analyzeWithLens(
                        images,
                        lensResults,vehicleYear
                );

        providers.add(geminiResult);

        // STEP 3: Prepare warnings

        List<String> warnings = new ArrayList<>();

        if (lensResult == null || !lensResult.success()) {

            warnings.add(
                    "Google Lens search failed: "
                            + (lensResult == null
                            ? "No response"
                            : lensResult.error())
            );
        }

        if (lensResults.isEmpty()) {

            warnings.add(
                    "No Google Lens results available"
            );
        }

        // STEP 4: Check Gemini result

        if (geminiResult == null || !geminiResult.success()) {

            warnings.add(
                    "Gemini analysis failed: "
                            + (geminiResult == null
                            ? "No response"
                            : geminiResult.error())
            );

            return new AnalysisResultDTO(
                    "VISION_A",
                    false,
                    null,
                    null,
                    null,
                    null,
                    null,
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

            warnings.add(
                    "Gemini did not provide a selection method"
            );
        }
        boolean fallback = "BEST_CANDIDATE_LOW_CONFIDENCE"
                .equals(geminiResult.selectionMethod());
        if (fallback){

            warnings.add(
                    "Best Lens candidate is below the confirmation threshold; manual validation required."
            );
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
// BATCH: 1 to 10 images, one distinct part per image
// ==========================================

    public BatchAnalysisResultDTO analyzeBatch(List<byte[]> images) {
        return analyzeBatch(images, null);
    }

    public BatchAnalysisResultDTO analyzeBatch(List<byte[]> images, Integer vehicleYear) {

        if (images == null || images.isEmpty()) {
            throw new IllegalArgumentException("No image provided");
        }

        if (images.size() > MAX_IMAGES) {
            throw new IllegalArgumentException(
                    "Maximum " + MAX_IMAGES + " images allowed"
            );
        }

        List<CompletableFuture<BatchItemDTO>> futures = new ArrayList<>();

        for (int i = 0; i < images.size(); i++) {

            final int index = i;
            final byte[] image = images.get(i);

            futures.add(CompletableFuture.supplyAsync(
                    () -> new BatchItemDTO(index, analyzeSafely(image,vehicleYear)),
                    batchExecutor
            ));
        }

        // join() keeps the original order of the uploaded images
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

    // One failing part must never break the whole batch
    private AnalysisResultDTO analyzeSafely(byte[] image , Integer vehicleYear) {

        try {

            return analyze(List.of(image),vehicleYear);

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
