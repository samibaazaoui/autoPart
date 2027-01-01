package org.example.backend.controller;

import lombok.RequiredArgsConstructor;
import org.example.backend.dto.PieceImageResponse;
import org.example.backend.service.PieceImageService;
import org.example.backend.service.ThumbnailService;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.MediaTypeFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/pieces/{pieceId}/images")
@RequiredArgsConstructor
public class PieceImageController {

    private final PieceImageService imageService;
    private final ThumbnailService thumbnailService;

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

    // DISPLAY THUMBNAIL
    @GetMapping("/{imageId}/thumb")
    public ResponseEntity<byte[]> getThumbnail(
            @PathVariable UUID pieceId,
            @PathVariable UUID imageId,
            Authentication authentication
    ) throws IOException {
        // Also checks ownership
        String filename = imageService.getImageFilename(
                pieceId,
                imageId,
                authentication.getName()
        );
        byte[] thumb = thumbnailService.get(filename);

        boolean jpeg = thumb.length > 1
                && thumb[0] == (byte) 0xFF && thumb[1] == (byte) 0xD8;

        MediaType contentType = jpeg
                ? MediaType.IMAGE_JPEG
                : MediaTypeFactory.getMediaType(filename)
                .orElse(MediaType.APPLICATION_OCTET_STREAM);

        return ResponseEntity.ok()
                .contentType(contentType)
                .cacheControl(CacheControl.maxAge(Duration.ofDays(7)).cachePrivate()) // ici
                .body(thumb);
    }
}