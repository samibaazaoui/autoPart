package org.example.backend.provider;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.RequiredArgsConstructor;

import org.example.backend.dto.LensResultDTO;
import org.example.backend.dto.ProviderResultDTO;

import org.example.backend.exception.ApiQuotaExceededException;

import org.example.backend.service.ApiKeyManager;
import org.example.backend.util.ApiQuotaDetector;

import org.example.backend.util.ImageCompressor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.stereotype.Component;

import org.springframework.web.reactive.function.BodyInserters;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientRequestException;

import org.springframework.web.util.UriComponentsBuilder;

import reactor.util.retry.Retry;

import java.net.URI;
import java.time.Duration;
import java.util.*;

@Component
@RequiredArgsConstructor
public class VisionBAdapter implements VisionProvider {

    private final WebClient webClient;

    private final ObjectMapper objectMapper;

    private final ApiKeyManager apiKeyManager;

    @Value("${ai.vision.b.url}")
    private String apiUrl;

    @Value("${ai.vision.b.upload-url}")
    private String uploadUrl;

    private static final int MAX_IMAGE_SIZE = 500 * 1024;

    @Override
    public String getProviderName() {
        return "VISION_B";
    }

    // ==========================================
    // MAIN ANALYSIS
    // ==========================================

    @Override
    public ProviderResultDTO analyze(List<byte[]> images) {

        if (images == null || images.isEmpty()) {
            return errorResult("No image provided.");
        }

        byte[] imageBytes;
        try {
            imageBytes = ImageCompressor.toJpegUnder(images.get(0), MAX_IMAGE_SIZE);
        } catch (Exception e) {
            return errorResult("Image compression failed: " + e.getMessage());
        }
        if (imageBytes == null || imageBytes.length == 0) {
            return errorResult("Image is empty.");
        }

        if (imageBytes.length > MAX_IMAGE_SIZE) {
            return errorResult(
                    "Image size exceeds 500 KB."
            );
        }

        Set<String> attemptedKeys = new HashSet<>();

        while (true) {

            String apiKey = apiKeyManager.getNextAvailableKey(
                    "SERPAPI",
                    attemptedKeys
            );

            if (apiKey == null) {

                return errorResult(
                        "All SerpApi keys are unavailable or exhausted. "
                                + "Next availability in: "
                                + apiKeyManager.getNextAvailableIn("SERPAPI")
                );
            }

            attemptedKeys.add(apiKey);

            try {

                // Both operations use the SAME key.

                String imageId = uploadImage(
                        imageBytes,
                        apiKey
                );

                List<LensResultDTO> lensResults =
                        searchGoogleLens(
                                imageId,
                                apiKey
                        );

                apiKeyManager.markSuccess(
                        "SERPAPI",
                        apiKey
                );

                return successResult(lensResults);

            } catch (Exception e) {

                if (ApiQuotaDetector.isQuotaExceeded(e)) {

                    apiKeyManager.markQuotaExceeded(
                            "SERPAPI",
                            apiKey
                    );

                    System.err.println(
                            "[SERPAPI] Quota exceeded. Switching API key."
                    );

                    continue;
                }

                if (e instanceof org.springframework.web.reactive.function.client.WebClientResponseException ex
                        && (ex.getStatusCode().value() == 401
                        || ex.getStatusCode().value() == 403)) {

                    apiKeyManager.markDisabled(
                            "SERPAPI",
                            apiKey
                    );

                    continue;
                }

                e.printStackTrace();

                return errorResult(e.getMessage());
            }
        }
    }

    // ==========================================
    // UPLOAD IMAGE
    // ==========================================

    private String uploadImage(
            byte[] imageBytes,
            String apiKey
    ) throws Exception {

        MultipartBodyBuilder builder =
                new MultipartBodyBuilder();

        builder.part("api_key", apiKey);

        builder.part(
                "image",
                new ByteArrayResource(imageBytes) {

                    @Override
                    public String getFilename() {
                        return "automotive-part.jpg";
                    }
                }
        ).contentType(MediaType.IMAGE_JPEG);

        String response = webClient.post()
                .uri(uploadUrl)
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(BodyInserters.fromMultipartData(
                        builder.build()
                ))
                .retrieve()
                .bodyToMono(String.class)
                // Retry only transient connection errors (reset, premature close)
                .retryWhen(Retry.backoff(2, Duration.ofMillis(500))
                        .filter(t -> t instanceof WebClientRequestException)
                        .onRetryExhaustedThrow((spec, signal) -> signal.failure()))
                .block();

        if (response == null || response.isBlank()) {

            throw new IllegalStateException(
                    "Empty response received from SerpApi upload."
            );
        }

        JsonNode root = objectMapper.readTree(response);

        checkSerpApiError(root);

        if (root.hasNonNull("image_id")) {

            return root.get("image_id").asText();
        }

        throw new IllegalStateException(
                "SerpApi did not return image_id."
        );
    }

    // ==========================================
    // GOOGLE LENS SEARCH
    // ==========================================

    private List<LensResultDTO> searchGoogleLens(
            String imageId,
            String apiKey
    ) throws Exception {

        URI uri = UriComponentsBuilder
                .fromUriString(apiUrl)
                .queryParam("image_id", imageId)
                .queryParam("api_key", apiKey)
                .queryParam("type", "visual_matches")
                .queryParam("hl", "fr")
                .build()
                .encode()
                .toUri();

        String response = webClient.get()
                .uri(uri)
                .retrieve()
                .bodyToMono(String.class)
                // Retry only transient connection errors (reset, premature close)
                .retryWhen(Retry.backoff(2, Duration.ofMillis(500))
                        .filter(t -> t instanceof WebClientRequestException)
                        .onRetryExhaustedThrow((spec, signal) -> signal.failure()))
                .block();

        if (response == null || response.isBlank()) {

            throw new IllegalStateException(
                    "Empty response received from Google Lens."
            );
        }

        JsonNode root = objectMapper.readTree(response);

        checkSerpApiError(root);

        List<LensResultDTO> results = new ArrayList<>();
        Set<String> seen = new HashSet<>();

        JsonNode visualMatches = root.path("visual_matches");

        if (visualMatches.isArray()) {

            for (JsonNode item : visualMatches) {

                String link = getText(item, "link");
                if (link != null && !seen.add(link)) {
                    continue; // same listing already kept
                }

                results.add(
                        new LensResultDTO(
                                getText(item, "title"),
                                getText(item, "source"),
                                link,
                                getText(item, "thumbnail")
                        )
                );

                if (results.size() >= 5) {
                    break;
                }
            }
        }

        return results;
    }

    // ==========================================
    // SERPAPI ERROR DETECTION
    // ==========================================

    private void checkSerpApiError(JsonNode root) {

        JsonNode error = root.path("error");

        if (!error.isMissingNode() && !error.isNull()) {

            String message = error.asText();

            if (message == null || message.isBlank()) {
                message = error.toString();
            }

            if (ApiQuotaDetector.isQuotaExceeded(
                    new RuntimeException(message)
            )) {

                throw new ApiQuotaExceededException(message);
            }

            throw new IllegalStateException(
                    "SerpApi error: " + message
            );
        }

        JsonNode status = root.path("search_metadata").path("status");

        if ("Error".equalsIgnoreCase(status.asText())) {

            String message = root.path("error")
                    .asText("SerpApi search failed.");

            if (ApiQuotaDetector.isQuotaExceeded(
                    new RuntimeException(message)
            )) {

                throw new ApiQuotaExceededException(message);
            }

            throw new IllegalStateException(message);
        }
    }

    // ==========================================
    // SUCCESS RESULT
    // ==========================================

    private ProviderResultDTO successResult(
            List<LensResultDTO> lensResults
    ) {

        if (lensResults.isEmpty()) {

            return new ProviderResultDTO(
                    getProviderName(),
                    true,

                    null,
                    null,
                    null,
                    null,
                    "Aucun résultat Google Lens.",
                    0.0,

                    null,

                    Collections.emptyList(),

                    null,
                    null,
                    null,
                    false,
                    0.0,
                    "NO_LENS_RESULTS",
                    Collections.emptyList(),
                    null
            );
        }

        return new ProviderResultDTO(
                getProviderName(),
                true,

                null,
                null,
                null,
                null,
                "Google Lens results retrieved successfully.",
                0.0,

                null,

                lensResults,

                null,
                null,
                null,
                null,
                null,
                "GOOGLE_LENS_SEARCH",
                Collections.emptyList(),
                null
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
                null,
                null,
                "GOOGLE_LENS_ERROR",
                Collections.emptyList(),
                null
        );
    }

    // ==========================================
    // JSON HELPER
    // ==========================================

    private String getText(JsonNode node, String field) {

        JsonNode value = node.get(field);

        if (value == null || value.isNull()) {
            return null;
        }

        String text = value.asText();

        return text.isBlank() ? null : text;
    }
}