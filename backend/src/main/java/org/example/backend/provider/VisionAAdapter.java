package org.example.backend.provider;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.RequiredArgsConstructor;

import lombok.extern.slf4j.Slf4j;
import org.example.backend.dto.*;
import org.example.backend.service.ApiKeyManager;
import org.example.backend.service.CandidateVerificationService;
import org.example.backend.service.DecisionEngine;
import org.example.backend.service.LensCandidateMatchingService;
import org.example.backend.util.ApiQuotaDetector;
import org.example.backend.util.ImageCompressor;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientRequestException;

import reactor.core.Exceptions;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.util.retry.Retry;

import java.time.Duration;
import java.util.*;
import java.util.concurrent.TimeoutException;

@Slf4j
@Component
@RequiredArgsConstructor
public class VisionAAdapter implements VisionProvider {

    private static final int MAX_ATTEMPTS =4;
    private static final int MAX_IMAGE_SIZE = 500 * 1024;
    private static final Duration GEMINI_TIMEOUT = Duration.ofSeconds(35);
    private static final Duration THUMBNAIL_TIMEOUT = Duration.ofSeconds(3);

    private final WebClient webClient;

    private final ObjectMapper objectMapper;

    private final ApiKeyManager apiKeyManager;

    private final LensCandidateMatchingService matchingService;
    private final DecisionEngine decisionEngine; // created in step 3

    private final CandidateVerificationService verificationService;

    private static final ObjectMapper LENIENT = com.fasterxml.jackson.databind.json.JsonMapper.builder()
            .enable(com.fasterxml.jackson.core.json.JsonReadFeature.ALLOW_UNQUOTED_FIELD_NAMES)
            .enable(com.fasterxml.jackson.core.json.JsonReadFeature.ALLOW_SINGLE_QUOTES)
            .enable(com.fasterxml.jackson.core.json.JsonReadFeature.ALLOW_TRAILING_COMMA)
            .build();

    @Value("${ai.vision.a.url}")
    private String apiUrl;

    // ==========================================
    // PROMPT
    // ==========================================


    private static final String PROMPT = """
    You are an expert in automotive parts identification.

    You will receive:
    1. One or multiple original images of an automotive part.
    2. A JSON list containing Google Lens visual search results.

    IMPORTANT: Perform THREE DISTINCT STEPS.
    
    ==========================================
                LANGUAGE AND NORMALIZATION RULES
                ==========================================
            
                The output language MUST be French.
            
                Apply these rules to ALL generated text fields:
            
                1. visualAnalysis.name:
                   Always use the standard French automotive part name.
            
                2. visualAnalysis.description:
                   Always write in French.
            
                3. candidates[].partName:
                   Translate and normalize the part name into French,
                   regardless of the original language of the Lens title.
            
                4. candidates[].contradictions:
                   Always describe contradictions in French.
            
                5. vehicleBrand:
                   Keep the official manufacturer brand name.
            
                6. vehicleModel:
                   Keep the official vehicle model designation.
                   Never translate model names.
            
                7. generation:
                   Preserve the original generation code (W206, W247, G20, etc.).
            
                8. oemReference:
                   Preserve the exact original OEM reference.
                   Never translate or modify it.
            
                IMPORTANT:
                - Lens titles may be written in any language.
                - Never copy a foreign-language part name directly.
                - Understand its meaning and return its French equivalent.
                - If the part cannot be identified reliably, return null.
                - Do not invent a translation that changes the actual part type.
            
                Use standard French automotive terminology.
     
     
    ==========================================
    STEP 1: INDEPENDENT VISUAL ANALYSIS
    ==========================================

    Analyze ALL original images independently.

    DO NOT use Google Lens results during this step.
    DO NOT infer information from Lens titles.

    Identify:
    - Part name
    - Brand, only if visually identifiable
    - Vehicle model, only if visually identifiable
    - Visible reference or OEM number
    - Physical characteristics
    - Shape, color and structure
    - Description
    - Confidence between 0 and 1

    Missing or uncertain attributes must remain null.

    Save this independent analysis in the "visualAnalysis" object.

    IMPORTANT:
    The visualAnalysis object must represent ONLY what you
    can determine from the original images.

==========================================
STEP 2: SCORE EVERY GOOGLE LENS CANDIDATE
==========================================

For EACH Lens result (use its index in the JSON list), independently:

A. Extract from its title ONLY. Use null if not explicit:
   partName, vehicleBrand, vehicleModel, generation,
   yearStart, yearEnd, oemReference.
   Do not confuse the vehicle brand with the seller or website.

B. Score from 0.0 to 1.0:
   - visualMatch: candidate thumbnail vs original images
   - partTypeMatch: same type of automotive part
   - vehicleMatch: brand/model coherent with what is visible
   - shapeMatch: contours, holes, fixings, connectors
   - descriptionMatch: title coherent with your visual analysis

C. List contradictions as short strings (empty list if none).

RULES:
- Do not give a high score because a title contains a part name.
- Do not favour the first result.
- Return exactly one entry per Lens result, even poor matches.
- Do NOT select a final result. The backend ranks candidates.
- If the Lens list is empty, return "candidates": [].
- Never invent a brand, model or OEM reference.

==========================================
OUTPUT
==========================================

Return ONLY a valid JSON object, without Markdown:

{
  "visualAnalysis": {
    "reference": null, "name": null, "brand": null,
    "model": null, "description": null, "confidence": 0.0
  },
  "candidates": [
    {
      "index": 0,
      "partName": null, "vehicleBrand": null, "vehicleModel": null,
      "generation": null, "yearStart": null, "yearEnd": null,
      "oemReference": null,
      "visualMatch": 0.0, "partTypeMatch": 0.0, "vehicleMatch": 0.0,
      "shapeMatch": 0.0, "descriptionMatch": 0.0,
      "contradictions": []
    }
  ]
}

- confidence and all match values are numbers between 0 and 1.
- Answer in French.
    """;


    @Override
    public String getProviderName() {
        return "VISION_A";
    }

    // ==========================================
    // ANALYZE WITHOUT LENS
    // ==========================================

    @Override
    public ProviderResultDTO analyze(List<byte[]> images) {

        return analyzeWithLens(
                images,
                Collections.emptyList()
        );
    }

    // ==========================================
    // ANALYZE WITH LENS
    // ==========================================


    public ProviderResultDTO analyzeWithLens(
            List<byte[]> images,
            List<LensResultDTO> lensResults
    ) {
        return analyzeWithLens(images, lensResults, null);
    }

    public ProviderResultDTO analyzeWithLens(
            List<byte[]> images,
            List<LensResultDTO> lensResults,
            Integer vehicleYear
    ) {

        if (images == null || images.isEmpty()) {
            return errorResult("No image provided");
        }

        List<LensResultDTO> safeLensResults =
                lensResults == null
                        ? Collections.emptyList()
                        : lensResults;

        Set<String> attemptedKeys = new HashSet<>();

        int attempt = 0;

        log.info("==================================================");
        log.info("[GEMINI] Starting analysis");
        log.info("[GEMINI] Configured API keys: {}",
                apiKeyManager.getKeyCount("GEMINI"));
        log.info("[GEMINI] Images received: {}", images.size());
        log.info("[GEMINI] Lens results received: {}",
                safeLensResults.size());
        log.info("==================================================");

        // Prepared ONCE, then reused by every attempt
        long prepStart = System.currentTimeMillis();
        List<byte[]> compressed = compressImages(images);
        Map<Integer, byte[]> thumbs = downloadThumbnails(safeLensResults);
        log.info("[GEMINI] Preparation took {} ms ({} thumbnails)",
                System.currentTimeMillis() - prepStart, thumbs.size());

        while (true) {

            String apiKey = attempt >= MAX_ATTEMPTS
                    ? null
                    : apiKeyManager.getNextAvailableKey("GEMINI", attemptedKeys);

            if (apiKey == null) {

                if (attempt >= MAX_ATTEMPTS) {
                    log.error("[GEMINI] Failed after {} attempts.", attempt);
                    return errorResult(
                            "Gemini analysis failed after " + attempt + " attempts."
                    );
                }

                log.error("[GEMINI] No more available API keys.");
                log.error("[GEMINI] Keys attempted: {}",
                        attemptedKeys.size());
                log.error("[GEMINI] Next availability in: {}",
                        apiKeyManager.getNextAvailableIn("GEMINI"));

                return errorResult(
                        "All Gemini API keys are unavailable or exhausted. "
                                + "Next availability in: "
                                + apiKeyManager.getNextAvailableIn("GEMINI")
                );
            }

            attemptedKeys.add(apiKey);
            attempt++;

            // Real key position in the pool (not the attempt counter)
            int keyNumber = apiKeyManager.getKeyNumber("GEMINI", apiKey);

            log.info("[GEMINI] Attempt #{} using API key #{}",
                    attempt, keyNumber);

            long start = System.currentTimeMillis();

            try {

                log.info("[GEMINI] Sending request to Gemini...");

                ProviderResultDTO result = executeGemini(
                        compressed,
                        safeLensResults,
                        thumbs,
                        apiKey,
                        vehicleYear
                );

                apiKeyManager.markSuccess("GEMINI", apiKey);

                log.info("[GEMINI] SUCCESS with API key #{} in {} ms",
                        keyNumber, System.currentTimeMillis() - start);
                log.info("[GEMINI] Analysis completed successfully.");
                log.info("==================================================");

                return result;

            } catch (Exception e) {

                log.warn("[GEMINI] Request failed with API key #{} after {} ms: {}",
                        keyNumber, System.currentTimeMillis() - start, e.getMessage());

                if (ApiQuotaDetector.isQuotaExceeded(e)) {

                    log.warn("[GEMINI] QUOTA EXCEEDED on API key #{}",
                            keyNumber);

                    apiKeyManager.markQuotaExceeded(
                            "GEMINI",
                            apiKey
                    );

                    log.warn("[GEMINI] API key #{} placed in cooldown.",
                            keyNumber);

                    log.warn("[GEMINI] Switching to next available API key...");

                    continue;
                }

                if (e instanceof org.springframework.web.reactive.function.client.WebClientResponseException ex
                        && (ex.getStatusCode().value() == 401
                        || ex.getStatusCode().value() == 403)) {

                    log.error("[GEMINI] Authentication error HTTP {} on key #{}",
                            ex.getStatusCode().value(), keyNumber);

                    apiKeyManager.markDisabled("GEMINI", apiKey);

                    log.warn("[GEMINI] Trying another API key...");

                    continue;
                }
                // ==========================================
                // 3. TEMPORARY SERVER ERRORS
                // ==========================================

                if (e instanceof org.springframework.web.reactive.function.client.WebClientResponseException ex) {

                    int status = ex.getStatusCode().value();

                    if (status == 408
                            || status == 500
                            || status == 502
                            || status == 503
                            || status == 504) {

                        log.warn(
                                "[GEMINI] Temporary HTTP {} error on key #{}.",
                                status,
                                keyNumber
                        );

                        log.warn(
                                "[GEMINI] Key is NOT disabled or placed in quota cooldown."
                        );

                        log.warn(
                                "[GEMINI] Switching to next available key..."
                        );

                        continue;
                    }
                }

                // ==========================================
                // 4. NETWORK ERRORS AND TIMEOUTS
                // ==========================================

                if (e instanceof WebClientRequestException) {

                    log.warn(
                            "[GEMINI] Network error with key #{}. Trying next key...",
                            keyNumber
                    );

                    continue;
                }

                if (Exceptions.unwrap(e) instanceof TimeoutException) {
                    log.warn("[GEMINI] Timeout with key #{}. Trying next key...", keyNumber);
                    continue;
                }

                if (e instanceof com.fasterxml.jackson.core.JsonProcessingException) {
                    log.warn("[GEMINI] Malformed JSON on key #{}. Trying next key...", keyNumber);
                    continue;
                }

                log.error("[GEMINI] Non-quota error. No automatic retry.",
                        e);

                return errorResult(e.getMessage());
            }
        }
    }


    // ==========================================
    // EXECUTE GEMINI WITH ONE KEY
    // ==========================================

    private ProviderResultDTO executeGemini(
            List<byte[]> images,
            List<LensResultDTO> lensResults,
            Map<Integer, byte[]> thumbs,
            String apiKey,
            Integer vehicleYear
    ) throws Exception {

        String lensJson = objectMapper.writeValueAsString(
                lensResults
        );

        String completePrompt = PROMPT
                + "\n\nGOOGLE LENS RESULTS:\n"
                + lensJson;

        List<Map<String, Object>> parts = new ArrayList<>();

        parts.add(Map.of("text", completePrompt));

        for (byte[] image : images) {

            if (image == null || image.length == 0) {
                continue;
            }

            parts.add(
                    Map.of(
                            "inline_data",
                            Map.of(
                                    "mime_type", "image/jpeg",
                                    "data", Base64.getEncoder()
                                            .encodeToString(image)
                            )
                    )
            );
        }

        // Checked before adding thumbnails: at least one original image is required
        if (parts.size() == 1) {
            throw new IllegalArgumentException(
                    "No valid image provided"
            );
        }

        for (int i = 0; i < lensResults.size(); i++) {
            byte[] thumb = thumbs.get(i);
            if (thumb == null || thumb.length == 0) continue;

            parts.add(Map.of("text", "Lens candidate image, index " + i + ":"));
            parts.add(Map.of("inline_data", Map.of(
                    "mime_type", "image/jpeg",
                    "data", Base64.getEncoder().encodeToString(thumb))));
        }

        Map<String, Object> request = Map.of(
                "contents",
                List.of(Map.of("parts", parts)),
                "generationConfig",
                Map.of(
                        "responseMimeType", "application/json",
                        "temperature", 0
                )
        );

        Map<?, ?> response = webClient.post()
                .uri(apiUrl)
                .header("x-goog-api-key", apiKey)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(request)
                .retrieve()
                .bodyToMono(Map.class)
                .timeout(GEMINI_TIMEOUT)
                // Retry only transient connection errors (reset, premature close).
                // HTTP 4xx/5xx are WebClientResponseException and are NOT retried here.
                .retryWhen(Retry.backoff(2, Duration.ofMillis(500))
                        .filter(t -> t instanceof WebClientRequestException)
                        .onRetryExhaustedThrow((spec, signal) -> signal.failure()))
                .block();

        if (response == null) {
            throw new RuntimeException(
                    "Empty Gemini response"
            );
        }

        JsonNode root = objectMapper.valueToTree(response);

        JsonNode geminiCandidates = root.path("candidates");

        if (!geminiCandidates.isArray() || geminiCandidates.isEmpty()) {

            JsonNode error = root.path("error");

            String message = error.path("message").asText(
                    "Gemini returned no candidates"
            );

            String status = error.path("status").asText("");

            if ("RESOURCE_EXHAUSTED".equalsIgnoreCase(status)) {
                throw new org.example.backend.exception.ApiQuotaExceededException(
                        message
                );
            }

            throw new RuntimeException(message);
        }

        String generatedText = root
                .path("candidates")
                .path(0)
                .path("content")
                .path("parts")
                .path(0)
                .path("text")
                .asText(null);

        if (generatedText == null || generatedText.isBlank()) {
            throw new RuntimeException(
                    "Gemini returned no text"
            );
        }

        JsonNode data;
        try {
            data = LENIENT.readTree(generatedText);
        } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
            log.warn("[GEMINI] Invalid JSON (first 600 chars): {}",
                    generatedText.substring(0, Math.min(600, generatedText.length())));
            throw ex;
        }

        // ==========================================
        // VISUAL ANALYSIS
        // ==========================================

        JsonNode visual = data.path("visualAnalysis");

        PartIdentificationDTO visualAnalysis =
                new PartIdentificationDTO(
                        cleanOem(getText(visual, "reference")),
                        getText(visual, "name"),
                        getText(visual, "brand"),
                        getText(visual, "model"),
                        getText(visual, "description"),
                        getDouble(visual, "confidence")
                );

        List<LensCandidateDTO> candidates = verificationService.verify(
                matchingService.rank(
                        parseCandidates(data.path("candidates"), lensResults),
                        visualAnalysis),
                vehicleYear,
                visualAnalysis.reference());

        LensCandidateDTO best = candidates.isEmpty() ? null : candidates.get(0);
        double bestScore = best == null ? 0.0 : best.matchingScore();

        String selectionMethod;
        String decision;

        if (best == null) {
            selectionMethod = "GEMINI_ONLY";
            double visualConf = visualAnalysis.confidence() == null ? 0.0 : visualAnalysis.confidence();
            decision = decisionEngine.decide(visualConf * 100.0);
        } else {
            decision = decisionEngine.decide(bestScore);
            selectionMethod = decisionEngine.isConfirmed(bestScore)
                    ? "GEMINI_LENS_MATCH"
                    : "BEST_CANDIDATE_LOW_CONFIDENCE";
        }
        if ("HIGH_CONFIDENCE".equals(decision) && best != null
                && ((best.vehicleModel() == null && best.oemReference() == null)
                || (best.contradictions() != null && !best.contradictions().isEmpty())
                || "INCOMPATIBLE".equals(best.yearCheck())
                || "DIFFERENT".equals(best.oemCheck()))) {
            decision = "MANUAL_VALIDATION";
        }

        log.info("[GEMINI] Candidates scored: {}", candidates.stream()
                .map(c -> c.index() + "=" + c.matchingScore()).toList());
        log.info("[GEMINI] Method: {} | decision: {}", selectionMethod, decision);

        String name  = visualAnalysis.name() != null ? visualAnalysis.name() : (best != null ? best.partName() : null);
        String brand = best != null && best.vehicleBrand() != null ? best.vehicleBrand() : visualAnalysis.brand();
        String model = best != null && best.vehicleModel() != null ? best.vehicleModel() : visualAnalysis.model();
        String reference = best != null && best.oemReference() != null ? best.oemReference() : visualAnalysis.reference();
        double confidence = best != null ? bestScore / 100.0
                : (visualAnalysis.confidence() == null ? 0.0 : visualAnalysis.confidence());

        return new ProviderResultDTO(
                getProviderName(), true,
                reference, name, brand, model,
                visualAnalysis.description(),
                confidence,
                null,
                lensResults,
                visualAnalysis,
                best == null ? null : best.lens(),
                best == null ? null : best.index(),
                "GEMINI_LENS_MATCH".equals(selectionMethod),
                bestScore / 100.0,   // kept on a 0..1 scale so the existing Angular display does not break
                selectionMethod,
                candidates,
                decision
        );
    }

    // ==========================================
    // ERROR RESULT
    // ==========================================

    private ProviderResultDTO errorResult(String message) {

        return new ProviderResultDTO(
                getProviderName(),
                false,

                null,
                null,
                null,
                null,
                null,
                0.0,

                message,

                Collections.emptyList(),

                null,
                null,
                null,
                false,
                0.0,
                "ERROR",
                Collections.emptyList(),
                null
        );
    }

    // ==========================================
    // JSON HELPERS
    // ==========================================

    private String getText(JsonNode node, String field) {

        JsonNode value = node.path(field);

        if (value.isMissingNode() || value.isNull()) {
            return null;
        }

        String text = value.asText().trim();

        return text.isEmpty() ? null : text;
    }

    private Double getDouble(JsonNode node, String field) {

        JsonNode value = node.path(field);

        if (value.isMissingNode()
                || value.isNull()
                || !value.isNumber()) {
            return 0.0;
        }

        return value.asDouble();
    }

    // ==========================================
    // IMAGE PREPARATION
    // ==========================================

    private List<byte[]> compressImages(List<byte[]> images) {
        List<byte[]> out = new ArrayList<>();
        for (byte[] image : images) {
            if (image == null || image.length == 0) continue;
            try {
                out.add(ImageCompressor.toJpegUnder(image, MAX_IMAGE_SIZE));
            } catch (Exception e) {
                log.warn("[GEMINI] Image compression failed, sending original: {}", e.getMessage());
                out.add(image);
            }
        }
        return out;
    }

    // Downloads all thumbnails in parallel; a failed one is simply skipped
    private Map<Integer, byte[]> downloadThumbnails(List<LensResultDTO> lens) {
        return Flux.range(0, lens.size())
                .flatMap(i -> {
                    String url = lens.get(i).thumbnail();
                    if (url == null || !url.startsWith("http")) {
                        return Mono.<Map.Entry<Integer, byte[]>>empty();
                    }
                    return Mono.defer(() -> webClient.get().uri(url).retrieve()
                                    .bodyToMono(byte[].class))
                            .timeout(THUMBNAIL_TIMEOUT)
                            .map(bytes -> Map.entry(i, bytes))
                            .onErrorResume(e -> {
                                log.warn("[GEMINI] Thumbnail download failed: {}", e.getMessage());
                                return Mono.empty();
                            });
                })
                .collectMap(Map.Entry::getKey, Map.Entry::getValue)
                .block();
    }

    private List<LensCandidateDTO> parseCandidates(
            JsonNode node, List<LensResultDTO> lensResults) {

        List<LensCandidateDTO> out = new ArrayList<>();
        if (!node.isArray()) return out;

        for (JsonNode c : node) {
            int idx = c.path("index").asInt(-1);
            if (idx < 0 || idx >= lensResults.size()) continue; // ignore invented indexes

            List<String> contradictions = new ArrayList<>();
            c.path("contradictions").forEach(x -> contradictions.add(x.asText()));

            out.add(new LensCandidateDTO(
                    idx, lensResults.get(idx), // Lens object comes from OUR list
                    getText(c, "partName"), getText(c, "vehicleBrand"),
                    getText(c, "vehicleModel"), getText(c, "generation"),
                    getInteger(c, "yearStart"), getInteger(c, "yearEnd"),
                    cleanOem(getText(c, "oemReference")),
                    getDouble(c, "visualMatch"), getDouble(c, "partTypeMatch"),
                    getDouble(c, "vehicleMatch"), getDouble(c, "shapeMatch"),
                    getDouble(c, "descriptionMatch"),
                    contradictions, 0.0, false,null,null));
        }
        return out;
    }

    private Integer getInteger(JsonNode node, String field) {
        JsonNode v = node.path(field);
        return v.isNumber() ? v.asInt() : null;
    }

    // Keeps only plausible OEM numbers (6+ chars with a run of 4+ digits); drops "A247", "LZ7G", "206 AMG", "1170"
    private static String cleanOem(String ref) {
        if (ref == null) return null;
        String r = ref.replaceAll("[\\s\\-.]", "");
        return r.length() >= 6 && r.matches(".*\\d{4,}.*") ? ref : null;
    }
}