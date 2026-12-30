
package org.example.backend.controller;

import org.example.backend.dto.PieceImageResponse;
import org.example.backend.service.PieceImageService;
import org.example.backend.util.ImageGate;
import java.io.IOException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;

import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.MediaTypeFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpStatus;

import org.springframework.security.core.Authentication;

import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/pieces/{pieceId}/images")
@RequiredArgsConstructor
public class PieceImageController {

    private final PieceImageService imageService;

    // ADD MULTIPLE IMAGES
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public List<PieceImageResponse> addImages(
            @PathVariable UUID pieceId,
            @RequestParam("files") List<MultipartFile> files,
            Authentication authentication
    ) {
        return imageService.addImages(
                pieceId,
                files,
                authentication.getName()
        );
    }

    // REPLACE IMAGE
    @PutMapping(
            value = "/{imageId}",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE
    )
    public PieceImageResponse replaceImage(
            @PathVariable UUID pieceId,
            @PathVariable UUID imageId,
            @RequestParam("file") MultipartFile file,
            Authentication authentication
    ) {
        return imageService.replaceImage(
                pieceId,
                imageId,
                file,
                authentication.getName()
        );
    }

    // DELETE IMAGE
    @DeleteMapping("/{imageId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteImage(
            @PathVariable UUID pieceId,
            @PathVariable UUID imageId,
            Authentication authentication
    ) {
        imageService.deleteImage(
                pieceId,
                imageId,
                authentication.getName()
        );
    }

    // DISPLAY IMAGE
    @GetMapping("/{imageId}/file")
    public ResponseEntity<Resource> getImage(
            @PathVariable UUID pieceId,
            @PathVariable UUID imageId,
            Authentication authentication
    ) {
        Resource resource = imageService.getImageFile(
                pieceId,
                imageId,
                authentication.getName()
        );

        MediaType contentType = MediaTypeFactory
                .getMediaType(resource)
                .orElse(MediaType.APPLICATION_OCTET_STREAM);

        return ResponseEntity.ok()
                .contentType(contentType)
                .body(resource);
    }
    // Keeps the 100 most recently used thumbnails in memory
    private final Map<String, byte[]> thumbnails = Collections.synchronizedMap(
            new LinkedHashMap<>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, byte[]> eldest) {
                    return size() > 100;
                }
            });

    @GetMapping("/{imageId}/thumb")
    public ResponseEntity<byte[]> getThumbnail(
            @PathVariable UUID pieceId,
            @PathVariable UUID imageId,
            Authentication authentication
    ) throws Exception {
        // Also checks ownership
        Resource resource = imageService.getImageFile(
                pieceId, imageId, authentication.getName());

        String key = resource.getFilename();
        byte[] thumb = thumbnails.get(key);

        if (thumb == null) {
            byte[] original = resource.getContentAsByteArray();
            try {
                thumb = ImageGate.compress(original, 80_000);
            } catch (IOException e) {
                thumb = original; // unsupported format
            }
            thumbnails.put(key, thumb);
        }

        boolean jpeg = thumb.length > 1
                && thumb[0] == (byte) 0xFF && thumb[1] == (byte) 0xD8;

        MediaType type = jpeg
                ? MediaType.IMAGE_JPEG
                : MediaTypeFactory.getMediaType(resource)
                .orElse(MediaType.APPLICATION_OCTET_STREAM);

        return ResponseEntity.ok().contentType(type).body(thumb);
    }
}

