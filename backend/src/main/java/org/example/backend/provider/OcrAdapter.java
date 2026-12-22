
package org.example.backend.provider;

import lombok.RequiredArgsConstructor;

import org.example.backend.dto.ProviderResultDTO;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.BodyInserters;
import org.springframework.web.reactive.function.client.WebClient;

import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class OcrAdapter implements VisionProvider {

    private final WebClient webClient;

    @Value("${ai.ocr.url}")
    private String apiUrl;

    @Value("${ai.ocr.key}")
    private String apiKey;

    @Override
    public String getProviderName() {
        return "OCR";
    }

    @Override
    public ProviderResultDTO analyze(List<byte[]> images) {

        try {

            if (images == null || images.isEmpty()) {
                throw new IllegalArgumentException("No image provided");
            }

            MultipartBodyBuilder builder = new MultipartBodyBuilder();

            // OCR.space configuration
            builder.part("language", "eng");
            builder.part("isOverlayRequired", "false");
            builder.part("OCREngine", "2");

            // First image
            byte[] image = images.get(0);

            builder.part("file",
                            new ByteArrayResource(image) {
                                @Override
                                public String getFilename() {
                                    return "automotive-part.jpg";
                                }
                            })
                    .contentType(MediaType.IMAGE_JPEG);

            // API request
            Map response = webClient.post()
                    .uri(apiUrl)
                    .header("apikey", apiKey)
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(BodyInserters.fromMultipartData(builder.build()))
                    .retrieve()
                    .bodyToMono(Map.class)
                    .block();

            if (response == null) {
                throw new RuntimeException("Empty OCR response");
            }

            // Check OCR errors
            Object error = response.get("ErrorMessage");

            if (Boolean.TRUE.equals(
                    response.get("IsErroredOnProcessing"))) {

                throw new RuntimeException(String.valueOf(error));
            }

            // Extract OCR text
            List<Map<String, Object>> parsedResults =
                    (List<Map<String, Object>>) response.get("ParsedResults");

            if (parsedResults == null || parsedResults.isEmpty()) {
                throw new RuntimeException("No text detected in image");
            }

            StringBuilder extractedText = new StringBuilder();

            for (Map<String, Object> result : parsedResults) {

                String text = (String) result.get("ParsedText");

                if (text != null && !text.isBlank()) {
                    extractedText.append(text).append("\n");
                }
            }

            String finalText = extractedText.toString().trim();

            if (finalText.isEmpty()) {
                throw new RuntimeException("OCR detected no readable text");
            }

            // Return OCR result using the new DTO
            return new ProviderResultDTO(
                    getProviderName(),  // provider
                    true,               // success
                    finalText,          // reference
                    null,               // name
                    null,               // brand
                    null,               // model
                    finalText,          // description
                    0.85,                // confidence
                    null,               // error
                    null,               // lensResults
                    null,               // visualAnalysis
                    null,               // selectedLensResult
                    null,               // selectedLensIndex
                    null,               // lensMatchFound
                    null,               // matchScore
                    "OCR",
                    List.of(),
                    null// selectionMethod
            );

        } catch (Exception e) {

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
}
