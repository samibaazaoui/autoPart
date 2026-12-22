
package org.example.backend.provider;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;

import org.example.backend.dto.ProviderResultDTO;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;

import java.util.*;

@Component
@RequiredArgsConstructor
public class VisionCAdapter implements VisionProvider {

    private final WebClient webClient;
    private final ObjectMapper objectMapper;

    @Value("${ai.vision.c.url}")
    private String apiUrl;

    @Value("${ai.vision.c.model}")
    private String model;

    @Value("${ai.vision.c.key}")
    private String apiKey;

    @Override
    public String getProviderName() {
        return "VISION_C";
    }

    @Override
    public ProviderResultDTO analyze(List<byte[]> images) {

        try {

            if (images == null || images.isEmpty()) {
                throw new IllegalArgumentException("No image provided");
            }

            List<Map<String, Object>> content = new ArrayList<>();

            content.add(Map.of(
                    "type", "text",
                    "text", """
                    Analyse ces images de pièces automobiles.

                    Retourne uniquement un objet JSON valide avec exactement
                    ces champs :

                    {
                      "reference": null,
                      "name": null,
                      "brand": null,
                      "model": null
                      "Year of fabrication ": null,
                      "description": null,
                      "confidence": 0.0
                    }

                    Règles :
                    - reference : uniquement une référence OEM clairement lisible.
                    - name : nom de la pièce automobile.
                    - brand : uniquement si des indices visuels fiables la confirment.
                    - model : uniquement si des indices visuels fiables le confirment.
                    - description : caractéristiques physiques visibles de la pièce.
                    - confidence : nombre entre 0 et 1.
                    - Ne transforme jamais une inscription manuscrite en référence OEM.
                    - Ne déduis pas la marque à partir d'un objet sans rapport avec la pièce.
                    - Utilise null si une information est inconnue.
                    - Réponds en français.
                    - N'ajoute aucun texte ou Markdown en dehors du JSON.
                    """
            ));

            for (byte[] image : images) {

                String base64 = Base64.getEncoder()
                        .encodeToString(image);

                String imageUrl = "data:image/jpeg;base64," + base64;

                content.add(Map.of(
                        "type", "image_url",
                        "image_url", Map.of("url", imageUrl)
                ));
            }

            Map<String, Object> message = Map.of(
                    "role", "user",
                    "content", content
            );

            Map<String, Object> request = Map.of(
                    "model", model,
                    "messages", List.of(message),
                    "temperature", 0.2,
                    "max_tokens", 2048,
                    "stream", false
            );

            Map response = webClient.post()
                    .uri(apiUrl)
                    .header("Authorization", "Bearer " + apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(request)
                    .retrieve()
                    .bodyToMono(Map.class)
                    .block();

            if (response == null || response.get("choices") == null) {
                throw new IllegalStateException(
                        "Réponse NVIDIA vide ou invalide"
                );
            }

            Map choice = (Map) ((List) response.get("choices")).get(0);

            Map responseMessage = (Map) choice.get("message");

            String result = (String) responseMessage.get("content");

            if (result == null || result.isBlank()) {
                throw new IllegalStateException(
                        "Le modèle NVIDIA n'a retourné aucun contenu"
                );
            }

            // Nettoyage éventuel des blocs Markdown
            result = result.trim()
                    .replaceAll("^```json\\s*", "")
                    .replaceAll("^```\\s*", "")
                    .replaceAll("\\s*```$", "")
                    .trim();

            // Conversion JSON
            JsonNode json = objectMapper.readTree(result);

            String reference = getTextOrNull(json, "reference");
            String name = getTextOrNull(json, "name");
            String brand = getTextOrNull(json, "brand");
            String modelName = getTextOrNull(json, "model");
            String description = getTextOrNull(json, "description");

            double confidence = json.hasNonNull("confidence")
                    ? json.get("confidence").asDouble(0.0)
                    : 0.0;

            confidence = Math.max(0.0, Math.min(1.0, confidence));

            // Return new ProviderResultDTO
            return new ProviderResultDTO(
                    getProviderName(),  // provider
                    true,               // success
                    reference,          // reference
                    name,               // name
                    brand,              // brand
                    modelName,           // model
                    description,         // description
                    confidence,          // confidence
                    null,                // error
                    null,                // lensResults
                    null,                // visualAnalysis
                    null,                // selectedLensResult
                    null,                // selectedLensIndex
                    null,                // lensMatchFound
                    null,                // matchScore
                    "VISION_C" ,
                    List.of(),
                    null// selectionMethod
            );

        } catch (Exception e) {

            e.printStackTrace();

            return new ProviderResultDTO(
                    getProviderName(),
                    false,
                    null,
                    null,
                    null,
                    null,
                    null,
                    0.0,
                    e.getMessage(),
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    List.of(),
                    null
            );
        }
    }

    private String getTextOrNull(JsonNode json, String field) {

        JsonNode value = json.get(field);

        if (value == null || value.isNull()) {
            return null;
        }

        String text = value.asText().trim();

        return text.isEmpty() ? null : text;
    }
}
