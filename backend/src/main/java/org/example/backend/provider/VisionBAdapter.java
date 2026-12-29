package org.example.backend.provider;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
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
import org.springframework.web.reactive.function.client.WebClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;
import reactor.util.retry.Retry;

import java.net.URI;
import java.time.Duration;
import java.util.*;

@Slf4j
@Component
@RequiredArgsConstructor
public class VisionBAdapter implements VisionProvider {

    private static final int MAX_IMAGE_SIZE = 500 * 1024;
    private static final int MAX_ESSAIS_LENS = 2;
    private static final String AUCUN_RESULTAT = "hasn't returned any results";

    private final WebClient webClient;
    private final ObjectMapper objectMapper;
    private final ApiKeyManager apiKeyManager;

    @Value("${ai.vision.b.url}")
    private String apiUrl;

    @Value("${ai.vision.b.upload-url}")
    private String uploadUrl;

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
            return errorResult("Image size exceeds 500 KB.");
        }

        // Identifie la même image d'un lot à l'autre
        String empreinte = Integer.toHexString(Arrays.hashCode(imageBytes));

        Set<String> attemptedKeys = new HashSet<>();

        while (true) {

            String apiKey = apiKeyManager.getNextAvailableKey("SERPAPI", attemptedKeys);

            if (apiKey == null) {
                return errorResult(
                        "All SerpApi keys are unavailable or exhausted. "
                                + "Next availability in: "
                                + apiKeyManager.getNextAvailableIn("SERPAPI"));
            }

            attemptedKeys.add(apiKey);

            try {

                // Upload et recherche utilisent la même clé
                String imageId = uploadImage(imageBytes, apiKey);

                List<LensResultDTO> lensResults = List.of();

                for (int essai = 1; essai <= MAX_ESSAIS_LENS && lensResults.isEmpty(); essai++) {
                    lensResults = searchGoogleLens(imageId, apiKey, essai, empreinte);
                }

                apiKeyManager.markSuccess("SERPAPI", apiKey);

                return successResult(lensResults);

            } catch (Exception e) {

                if (ApiQuotaDetector.isQuotaExceeded(e)) {
                    apiKeyManager.markQuotaExceeded("SERPAPI", apiKey);
                    log.warn("[SERPAPI] Quota exceeded. Switching API key.");
                    continue;
                }

                if (e instanceof WebClientResponseException ex
                        && (ex.getStatusCode().value() == 401
                        || ex.getStatusCode().value() == 403)) {
                    apiKeyManager.markDisabled("SERPAPI", apiKey);
                    continue;
                }

                log.error("[LENS ERREUR] image={}", empreinte, e);

                return errorResult(e.getMessage());
            }
        }
    }

    // ==========================================
    // UPLOAD IMAGE
    // ==========================================

    private String uploadImage(byte[] imageBytes, String apiKey) throws Exception {

        MultipartBodyBuilder builder = new MultipartBodyBuilder();

        builder.part("api_key", apiKey);

        builder.part("image", new ByteArrayResource(imageBytes) {
            @Override
            public String getFilename() {
                return "automotive-part.jpg";
            }
        }).contentType(MediaType.IMAGE_JPEG);

        String response = webClient.post()
                .uri(uploadUrl)
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(BodyInserters.fromMultipartData(builder.build()))
                .retrieve()
                .bodyToMono(String.class)
                .retryWhen(Retry.backoff(2, Duration.ofMillis(500))
                        .filter(t -> t instanceof WebClientRequestException)
                        .onRetryExhaustedThrow((spec, signal) -> signal.failure()))
                .block();

        if (response == null || response.isBlank()) {
            throw new IllegalStateException("Empty response received from SerpApi upload.");
        }

        JsonNode root = objectMapper.readTree(response);

        checkSerpApiError(root);

        if (root.hasNonNull("image_id")) {
            return root.get("image_id").asText();
        }

        throw new IllegalStateException("SerpApi did not return image_id.");
    }

    // ==========================================
    // GOOGLE LENS SEARCH
    // ==========================================

    private List<LensResultDTO> searchGoogleLens(
            String imageId, String apiKey, int essai, String empreinte
    ) throws Exception {

        UriComponentsBuilder builder = UriComponentsBuilder
                .fromUriString(apiUrl)
                .queryParam("image_id", imageId)
                .queryParam("api_key", apiKey)
                .queryParam("type", "visual_matches")
                .queryParam("hl", "fr");

        // Au 2e essai, ne pas reprendre la réponse en cache
        if (essai > 1) {
            builder.queryParam("no_cache", "true");
        }

        URI uri = builder.build().encode().toUri();
        long debut = System.currentTimeMillis();

        String response = webClient.get()
                .uri(uri)
                .retrieve()
                .bodyToMono(String.class)
                .retryWhen(Retry.backoff(2, Duration.ofMillis(500))
                        .filter(t -> t instanceof WebClientRequestException)
                        .onRetryExhaustedThrow((spec, signal) -> signal.failure()))
                .block();

        if (response == null || response.isBlank()) {
            throw new IllegalStateException("Empty response received from Google Lens.");
        }

        JsonNode root = objectMapper.readTree(response);

        String erreur = root.path("error").asText("");

        // "Aucun résultat" n'est pas une panne
        if (!erreur.contains(AUCUN_RESULTAT)) {
            checkSerpApiError(root);
        }

        List<LensResultDTO> results = new ArrayList<>();
        Set<String> seen = new HashSet<>();

        JsonNode visualMatches = root.path("visual_matches");

        if (visualMatches.isArray()) {
            for (JsonNode item : visualMatches) {

                String link = getText(item, "link");
                if (link != null && !seen.add(link)) {
                    continue;
                }

                results.add(new LensResultDTO(
                        getText(item, "title"),
                        getText(item, "source"),
                        link,
                        getText(item, "thumbnail")));

                if (results.size() >= 5) {
                    break;
                }
            }
        }

        long duree = System.currentTimeMillis() - debut;

        if (results.isEmpty()) {
            JsonNode meta = root.path("search_metadata");
            log.warn("[LENS VIDE] image={} essai={} durée={}ms search_id={} statut={} erreur='{}' html={}",
                    empreinte, essai, duree,
                    meta.path("id").asText(), meta.path("status").asText(),
                    erreur, meta.path("raw_html_file").asText());
        } else if (essai > 1) {
            log.info("[LENS RECUPERE] image={} essai={} résultats={} durée={}ms",
                    empreinte, essai, results.size(), duree);
        }

        return results;
    }

    // ==========================================
    // SERPAPI ERROR DETECTION
    // ==========================================

    private void checkSerpApiError(JsonNode root) {

        String message = null;
        JsonNode error = root.path("error");

        if (!error.isMissingNode() && !error.isNull()) {
            String texte = error.asText().isBlank() ? error.toString() : error.asText();
            message = "SerpApi error: " + texte;
        } else if ("Error".equalsIgnoreCase(
                root.path("search_metadata").path("status").asText())) {
            message = "SerpApi search failed.";
        }

        if (message == null) {
            return;
        }

        if (ApiQuotaDetector.isQuotaExceeded(new RuntimeException(message))) {
            throw new ApiQuotaExceededException(message);
        }

        throw new IllegalStateException(message);
    }

    // ==========================================
    // RESULTS
    // ==========================================

    private ProviderResultDTO successResult(List<LensResultDTO> lensResults) {

        if (lensResults.isEmpty()) {
            return new ProviderResultDTO(
                    getProviderName(), true,
                    null, null, null, null,
                    "Aucun résultat Google Lens.", 0.0,
                    null,
                    Collections.emptyList(),
                    null, null, null, false, 0.0,
                    "NO_LENS_RESULTS",
                    Collections.emptyList(),
                    null);
        }

        return new ProviderResultDTO(
                getProviderName(), true,
                null, null, null, null,
                "Google Lens results retrieved successfully.", 0.0,
                null,
                lensResults,
                null, null, null, null, null,
                "GOOGLE_LENS_SEARCH",
                Collections.emptyList(),
                null);
    }

    private ProviderResultDTO errorResult(String message) {
        return new ProviderResultDTO(
                getProviderName(), false,
                null, null, null, null,
                null, 0.0,
                message,
                Collections.emptyList(),
                null, null, null, null, null,
                "GOOGLE_LENS_ERROR",
                Collections.emptyList(),
                null);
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